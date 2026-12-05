"""Pruebas de integración del repositorio contra PostgreSQL.

Se saltan si la base configurada no está disponible (por ejemplo, sin `docker compose up`).
En CI el servicio PostgreSQL del workflow las ejecuta.
"""

import asyncio
from collections.abc import AsyncIterator
from contextlib import asynccontextmanager
from dataclasses import replace
from datetime import UTC, datetime, timedelta
from types import SimpleNamespace
from uuid import uuid4

import pytest
from fastapi import FastAPI
from httpx import ASGITransport, AsyncClient
from pydantic import SecretStr
from sqlalchemy import delete, select, text, update
from sqlalchemy.ext.asyncio import (
    AsyncSession,
    async_sessionmaker,
    create_async_engine,
)

from app.adapter.inbound.web.internal_messages import internal_messages_router
from app.adapter.outbound.persistence import message_repository as message_repository_module
from app.adapter.outbound.persistence.attachment_deletion_repository import (
    SqlAttachmentDeletionRepository,
)
from app.adapter.outbound.persistence.attachment_replay_repository import (
    SqlAttachmentReplayRepository,
)
from app.adapter.outbound.persistence.dm_conversation_repository import (
    SqlAlchemyDmConversationRepository,
)
from app.adapter.outbound.persistence.message_repository import (
    SqlAlchemyMessageRepository,
)
from app.adapter.outbound.persistence.migrations import run_migrations
from app.adapter.outbound.persistence.models import (
    AttachmentDeletionModel,
    DmConversationModel,
    MessageModel,
    PreparedMessageAttachmentModel,
    ScopeGuardModel,
)
from app.application.errors import (
    AttachmentUnavailableError,
    ChannelNotFoundError,
    InvalidMessageContentError,
)
from app.application.model.mentions import MentionToken
from app.application.model.message import SCOPE_CHANNEL, SCOPE_DM, Message
from app.application.port.outbound.message_upload import AttachmentClosureRequest
from app.core.config import settings
from app.core.database import async_database_url

TEST_AUTHOR = "test-repository"
OTHER_TEST_AUTHOR = "test-repository-otro"


@pytest.fixture
async def sessions() -> AsyncIterator[async_sessionmaker]:
    engine = create_async_engine(async_database_url(settings.database_url.get_secret_value()))
    try:
        async with engine.connect() as connection:
            await connection.execute(text("SELECT 1"))
    except Exception:
        await engine.dispose()
        pytest.skip("PostgreSQL no disponible")

    await run_migrations(engine, settings.migration_path)
    sessions = async_sessionmaker(engine, expire_on_commit=False)
    yield sessions

    async with engine.begin() as connection:
        await connection.execute(
            delete(AttachmentDeletionModel).where(AttachmentDeletionModel.actor_id == TEST_AUTHOR)
        )
        await connection.execute(
            delete(MessageModel).where(
                MessageModel.author_username.in_([TEST_AUTHOR, OTHER_TEST_AUTHOR])
            )
        )
        await connection.execute(
            delete(PreparedMessageAttachmentModel).where(
                PreparedMessageAttachmentModel.author_username.in_([TEST_AUTHOR, OTHER_TEST_AUTHOR])
            )
        )
        await connection.execute(
            delete(DmConversationModel).where(
                DmConversationModel.user_low == TEST_AUTHOR,
                DmConversationModel.user_high == OTHER_TEST_AUTHOR,
            )
        )
    await engine.dispose()


@pytest.fixture
def repository(sessions: async_sessionmaker) -> SqlAlchemyMessageRepository:
    return SqlAlchemyMessageRepository(sessions)


@pytest.mark.parametrize("scope", [SCOPE_CHANNEL, SCOPE_DM])
async def test_attachment_delete_commits_one_obligation_and_replays_until_result(sessions, scope):
    messages = SqlAlchemyMessageRepository(sessions, attachment_deletion_enabled=True)
    deletions = SqlAttachmentDeletionRepository(sessions)
    upload_id, scope_id = uuid4(), uuid4()
    await messages.record_prepared_attachment(
        upload_id,
        TEST_AUTHOR,
        scope,
        scope_id,
        filename="informe.pdf",
        link_before=datetime.now(UTC) + timedelta(days=1),
    )
    original, _ = await messages.save_if_absent(
        replace(
            _message(uuid4()),
            scope_type=scope,
            scope_id=scope_id,
            content="",
            attachment_upload_id=upload_id,
        )
    )
    assert original.attachment_filename == "informe.pdf"
    assert original.content == ""
    assert (await messages.list_by_scope(scope, scope_id, limit=10)) == [original]
    now = datetime.now(UTC)
    await asyncio.gather(
        *[
            messages.mark_deleted(original.id, deleted_by=TEST_AUTHOR, deleted_at=now)
            for _ in range(2)
        ]
    )
    (first,) = await deletions.claim(original.id, None)
    await deletions.confirm(first)
    assert first.upload_id == upload_id
    assert first.scope_type == scope
    assert await deletions.claim(original.id, None) == []
    async with sessions.begin() as session:
        await session.execute(
            update(AttachmentDeletionModel)
            .where(AttachmentDeletionModel.deletion_id == first.deletion_id)
            .values(next_attempt_at=now)
        )
    (repeated,) = await deletions.claim(original.id, datetime.now(UTC))
    assert repeated.deletion_id == first.deletion_id
    await deletions.accept_result(first.deletion_id, upload_id, "COMPLETED")
    assert await deletions.claim(original.id, datetime.now(UTC) + timedelta(days=7)) == []


async def test_attachment_filename_is_stable_when_preparation_is_replayed(repository):
    upload_id, channel_id = uuid4(), uuid4()
    deadline = datetime.now(UTC) + timedelta(days=1)
    preparation = (upload_id, TEST_AUTHOR, SCOPE_CHANNEL, channel_id)
    await repository.record_prepared_attachment(*preparation, link_before=deadline)
    await repository.record_prepared_attachment(
        *preparation, link_before=deadline, filename="informe.pdf"
    )
    with pytest.raises(AttachmentUnavailableError):
        await repository.record_prepared_attachment(
            *preparation, link_before=deadline, filename="otro.pdf"
        )
    saved = await repository.save(
        replace(_message(uuid4(), channel_id=channel_id), attachment_upload_id=upload_id)
    )
    assert saved.attachment_filename == "informe.pdf"
    assert await repository.find_by_id(saved.id) == saved


async def test_attachment_recovery_window_is_weekly_and_shared(sessions):
    deletions = SqlAttachmentDeletionRepository(sessions)
    async with sessions.begin() as session:
        await session.execute(
            text("""
            UPDATE attachment_deletion_recovery SET next_run_at = statement_timestamp() WHERE id
        """)
        )
    first, second = await asyncio.gather(deletions.start_week(), deletions.start_week())
    (claimed,) = [cutoff for cutoff, following in (first, second) if cutoff is not None]
    assert first[1] == second[1]
    assert timedelta(days=7) <= first[1] - claimed < timedelta(days=7, seconds=1)


def _message(nonce, *, channel_id=None, content: str = "hola") -> Message:
    return Message(
        id=uuid4(),
        scope_type=SCOPE_CHANNEL,
        scope_id=channel_id or uuid4(),
        author_username=TEST_AUTHOR,
        content=content,
        created_at=datetime.now(UTC),
        nonce=nonce,
    )


def _channel_message(channel_id, content: str, *, deleted: bool = False) -> Message:
    return Message(
        id=uuid4(),
        scope_type=SCOPE_CHANNEL,
        scope_id=channel_id,
        author_username=TEST_AUTHOR,
        content=content,
        created_at=datetime.now(UTC),
        deleted_at=datetime.now(UTC) if deleted else None,
        deleted_by=TEST_AUTHOR if deleted else None,
        nonce=uuid4(),
    )


async def test_attachment_is_consumed_atomically_and_cannot_be_reused(
    repository: SqlAlchemyMessageRepository,
) -> None:
    upload_id, channel_id, nonce = uuid4(), uuid4(), uuid4()
    deadline = datetime.now(UTC) + timedelta(hours=24)
    await repository.record_prepared_attachment(
        upload_id,
        TEST_AUTHOR,
        SCOPE_CHANNEL,
        channel_id,
        filename="informe-ñ.pdf",
        link_before=deadline,
    )
    message = replace(_message(nonce, channel_id=channel_id), attachment_upload_id=upload_id)

    outcomes = await asyncio.gather(
        repository.save_if_absent(message),
        repository.save_if_absent(replace(message, id=uuid4(), nonce=uuid4())),
        return_exceptions=True,
    )
    accepted = [outcome for outcome in outcomes if isinstance(outcome, tuple)]
    rejected = [outcome for outcome in outcomes if isinstance(outcome, AttachmentUnavailableError)]
    assert len(accepted) == len(rejected) == 1
    saved, created = accepted[0]
    assert created
    persisted, created_again = await repository.save_if_absent(
        replace(message, id=uuid4(), nonce=saved.nonce)
    )
    assert not created_again
    assert persisted.attachment_upload_id == upload_id
    assert saved.attachment_filename == persisted.attachment_filename == "informe-ñ.pdf"
    assert (await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=10)) == [saved]
    assert await repository.has_active_channel_attachment(upload_id, channel_id)
    assert not await repository.has_active_channel_attachment(upload_id, uuid4())
    await repository.mark_deleted(saved.id, deleted_by=TEST_AUTHOR, deleted_at=datetime.now(UTC))
    assert not await repository.has_active_channel_attachment(upload_id, channel_id)
    with pytest.raises(AttachmentUnavailableError):
        await repository.save_if_absent(replace(message, id=uuid4(), nonce=uuid4()))


@pytest.mark.parametrize("scope", [SCOPE_CHANNEL, SCOPE_DM])
@pytest.mark.parametrize("confirm_before_link", [False, True])
async def test_attachment_confirmation_survives_link_and_is_idempotent(
    repository, scope, confirm_before_link
):
    upload_id, scope_id = uuid4(), uuid4()
    now = datetime.now(UTC)
    assert await repository.confirm_attachment(upload_id, 123, now) == "MISSING"
    await repository.record_prepared_attachment(
        upload_id, TEST_AUTHOR, scope, scope_id, link_before=now + timedelta(days=1)
    )
    if confirm_before_link:
        assert await repository.confirm_attachment(upload_id, 123, now) == "APPLIED"
    message = replace(
        _message(uuid4(), channel_id=scope_id),
        scope_type=scope,
        attachment_upload_id=upload_id,
    )
    saved, created = await repository.save_if_absent(message)
    assert created and saved.attachment_confirmed is confirm_before_link
    if not confirm_before_link:
        assert await repository.confirm_attachment(upload_id, 123, now) == "APPLIED"
    assert await repository.confirm_attachment(upload_id, 456, now) == "CONFLICT"
    assert await repository.confirm_attachment(upload_id, 123, now) == "DUPLICATE"
    persisted = await repository.find_by_id(saved.id)
    assert persisted is not None and persisted.attachment_confirmed


@pytest.mark.parametrize("linked", [False, True])
async def test_attachment_confirmation_ignores_terminal_preparations(repository, linked):
    upload_id, scope_id = uuid4(), uuid4()
    now = datetime.now(UTC)
    if linked:
        await repository.record_prepared_attachment(
            upload_id, TEST_AUTHOR, SCOPE_CHANNEL, scope_id, link_before=now + timedelta(days=1)
        )
        message, _ = await repository.save_if_absent(
            replace(_message(uuid4(), channel_id=scope_id), attachment_upload_id=upload_id)
        )
        await repository.mark_deleted(message.id, deleted_by=TEST_AUTHOR, deleted_at=now)
    else:
        assert (
            await repository.close_unlinked_attachment(
                AttachmentClosureRequest(
                    upload_id, TEST_AUTHOR, SCOPE_CHANNEL, scope_id, now - timedelta(seconds=1)
                )
            )
            == "CLOSED"
        )
    assert await repository.confirm_attachment(upload_id, 123, now) == "IGNORED"


async def test_attachment_confirmation_can_be_reapplied_after_rollback(repository, sessions):
    upload_id, scope_id = uuid4(), uuid4()
    now = datetime.now(UTC)
    await repository.record_prepared_attachment(
        upload_id, TEST_AUTHOR, SCOPE_CHANNEL, scope_id, link_before=now + timedelta(days=1)
    )

    class FailingCommit:
        @asynccontextmanager
        async def begin(self):
            async with sessions.begin() as session:
                yield session
                await session.flush()
                raise RuntimeError("transaction aborted before commit")

    interrupted = SqlAlchemyMessageRepository(FailingCommit())
    with pytest.raises(RuntimeError, match="transaction aborted"):
        await interrupted.confirm_attachment(upload_id, 123, now)
    assert await repository.confirm_attachment(upload_id, 123, now) == "APPLIED"


async def test_replay_window_and_claim_are_shared_between_replicas(repository, sessions):
    first = SqlAttachmentReplayRepository(sessions)
    second = SqlAttachmentReplayRepository(sessions)
    upload_id, scope_id, unlinked_id = uuid4(), uuid4(), uuid4()
    now = datetime.now(UTC)
    for key in (upload_id, unlinked_id):
        await repository.record_prepared_attachment(
            key, TEST_AUTHOR, SCOPE_CHANNEL, scope_id, link_before=now + timedelta(days=1)
        )
    saved, _ = await repository.save_if_absent(
        replace(_message(uuid4(), channel_id=scope_id), attachment_upload_id=upload_id)
    )
    async with sessions.begin() as session:
        await session.execute(
            update(PreparedMessageAttachmentModel)
            .where(PreparedMessageAttachmentModel.upload_id.in_([upload_id, unlinked_id]))
            .values(replay_after=now)
        )
        await session.execute(text("UPDATE attachment_replay_window SET next_run_at = now()"))
    windows = await asyncio.gather(first.start_window(), second.start_window())
    cutoffs = [cutoff for cutoff, _ in windows if cutoff is not None]
    assert len(cutoffs) == 1
    claims = await asyncio.gather(
        *(repo.claim_confirmations(cutoffs[0]) for repo in (first, second))
    )
    rows = [row for batch in claims for row in batch]
    assert [row.upload_id for row in rows] == [upload_id]

    # An abandoned claim is eligible again when the lease expires, with a new token.
    recovered = await second.claim_confirmations(cutoffs[0] + timedelta(minutes=6))
    assert len(recovered) == 1 and recovered[0].replay_token != rows[0].replay_token
    await first.mark_requested(rows[0], cutoffs[0])
    async with sessions.begin() as session:
        current = await session.get(PreparedMessageAttachmentModel, upload_id)
        assert current.replay_token == recovered[0].replay_token
    assert await repository.confirm_attachment(upload_id, 123, now) == "APPLIED"
    assert await second.claim_confirmations(cutoffs[0] + timedelta(days=1)) == []
    await repository.mark_deleted(saved.id, deleted_by=TEST_AUTHOR, deleted_at=now)
    async with sessions.begin() as session:
        await session.execute(
            update(PreparedMessageAttachmentModel)
            .where(PreparedMessageAttachmentModel.upload_id == upload_id)
            .values(confirmed_generation=None, confirmed_at=None)
        )
    assert await second.claim_confirmations(cutoffs[0] + timedelta(days=2)) == []


async def test_closed_replay_is_terminal_for_pending_confirmation(repository, sessions):
    upload_id, scope_id = uuid4(), uuid4()
    now = datetime.now(UTC)
    await repository.record_prepared_attachment(
        upload_id, TEST_AUTHOR, SCOPE_CHANNEL, scope_id, link_before=now + timedelta(days=1)
    )
    await repository.save_if_absent(
        replace(_message(uuid4(), channel_id=scope_id), attachment_upload_id=upload_id)
    )
    replays = SqlAttachmentReplayRepository(sessions)
    await replays.mark_closed(upload_id)
    await replays.mark_closed(upload_id)
    assert await replays.claim_confirmations(now + timedelta(minutes=1)) == []
    assert await repository.confirm_attachment(upload_id, 123, now) == "IGNORED"


async def test_invalid_attachment_identity_rolls_back_message_and_preserves_owner_claim(
    repository: SqlAlchemyMessageRepository,
) -> None:
    upload_id, channel_id, nonce = uuid4(), uuid4(), uuid4()
    await repository.record_prepared_attachment(
        upload_id,
        TEST_AUTHOR,
        SCOPE_CHANNEL,
        channel_id,
        link_before=datetime.now(UTC) + timedelta(hours=24),
    )
    message = replace(
        _message(nonce, channel_id=channel_id), content="", attachment_upload_id=upload_id
    )

    with pytest.raises(AttachmentUnavailableError):
        await repository.save_if_absent(replace(message, author_username=OTHER_TEST_AUTHOR))
    with pytest.raises(AttachmentUnavailableError):
        await repository.save_if_absent(replace(message, scope_id=uuid4()))
    assert await repository.find_by_author_and_nonce(TEST_AUTHOR, nonce) is None
    assert await repository.find_by_author_and_nonce(OTHER_TEST_AUTHOR, nonce) is None
    saved, created = await repository.save_if_absent(message)
    assert created
    assert saved.content == ""
    assert saved.attachment_upload_id == upload_id


async def test_repository_refuses_empty_content_without_an_attachment(repository) -> None:
    message = _message(uuid4())
    with pytest.raises(InvalidMessageContentError):
        await repository.save_if_absent(replace(message, content=""))
    saved = await repository.save(message)
    with pytest.raises(InvalidMessageContentError):
        await repository.update_content(saved.id, content="", edited_at=datetime.now(UTC))
    assert await repository.find_by_id(saved.id) == saved


async def test_expired_attachment_cannot_be_linked_or_extended_by_prepare_replay(
    repository: SqlAlchemyMessageRepository,
) -> None:
    now = datetime.now(UTC)
    upload_id, channel_id = uuid4(), uuid4()
    message = replace(_message(uuid4(), channel_id=channel_id), attachment_upload_id=upload_id)
    await repository.record_prepared_attachment(
        upload_id, TEST_AUTHOR, SCOPE_CHANNEL, channel_id, link_before=now - timedelta(seconds=1)
    )
    await repository.record_prepared_attachment(
        upload_id, TEST_AUTHOR, SCOPE_CHANNEL, channel_id, link_before=now + timedelta(days=1)
    )

    with pytest.raises(AttachmentUnavailableError):
        await repository.save_if_absent(message)
    assert await repository.find_by_author_and_nonce(TEST_AUTHOR, message.nonce) is None


async def test_committed_message_can_be_replayed_after_its_attachment_deadline(
    repository: SqlAlchemyMessageRepository, sessions: async_sessionmaker
) -> None:
    upload_id, channel_id = uuid4(), uuid4()
    message = replace(_message(uuid4(), channel_id=channel_id), attachment_upload_id=upload_id)
    await repository.record_prepared_attachment(
        upload_id,
        TEST_AUTHOR,
        SCOPE_CHANNEL,
        channel_id,
        link_before=datetime.now(UTC) + timedelta(days=1),
    )
    original, created = await repository.save_if_absent(message)
    assert created
    async with sessions.begin() as session:
        await session.execute(
            update(PreparedMessageAttachmentModel)
            .where(PreparedMessageAttachmentModel.upload_id == upload_id)
            .values(link_before=datetime.now(UTC) - timedelta(seconds=1))
        )

    replayed, created = await repository.save_if_absent(replace(message, id=uuid4()))
    assert not created
    assert replayed == original
    assert await repository.has_active_channel_attachment(upload_id, channel_id)


async def test_legacy_preparations_keep_their_previous_behavior_until_deadline_is_known(
    repository: SqlAlchemyMessageRepository, sessions: async_sessionmaker
) -> None:
    legacy_id, replayed_id, channel_id = uuid4(), uuid4(), uuid4()
    async with sessions.begin() as session:
        session.add_all(
            [
                PreparedMessageAttachmentModel(
                    upload_id=upload_id,
                    author_username=TEST_AUTHOR,
                    scope_type=SCOPE_CHANNEL,
                    scope_id=channel_id,
                )
                for upload_id in (legacy_id, replayed_id)
            ]
        )

    message = _message(uuid4(), channel_id=channel_id)
    await repository.save_if_absent(replace(message, attachment_upload_id=legacy_id))
    await repository.record_prepared_attachment(
        replayed_id,
        TEST_AUTHOR,
        SCOPE_CHANNEL,
        channel_id,
        link_before=datetime.now(UTC) - timedelta(seconds=1),
    )
    with pytest.raises(AttachmentUnavailableError):
        await repository.save_if_absent(
            replace(message, id=uuid4(), nonce=uuid4(), attachment_upload_id=replayed_id)
        )


async def test_cleanup_persists_tombstone_even_when_prepare_did_not_arrive(
    repository: SqlAlchemyMessageRepository,
) -> None:
    now = datetime.now(UTC)
    request = AttachmentClosureRequest(uuid4(), TEST_AUTHOR, "channel", uuid4(), now)
    assert (
        await repository.close_unlinked_attachment(
            replace(request, eligible_at=now + timedelta(days=1))
        )
        == "NOT_DUE"
    )
    assert await repository.close_unlinked_attachment(request) == "CLOSED"
    assert await repository.close_unlinked_attachment(request) == "CLOSED"
    assert (
        await repository.close_unlinked_attachment(replace(request, scope_id=uuid4())) == "CONFLICT"
    )
    with pytest.raises(AttachmentUnavailableError):
        await repository.record_prepared_attachment(
            request.upload_id, TEST_AUTHOR, SCOPE_CHANNEL, request.scope_id, link_before=now
        )
    with pytest.raises(AttachmentUnavailableError):
        await repository.save_if_absent(
            replace(
                _message(uuid4(), channel_id=request.scope_id),
                attachment_upload_id=request.upload_id,
            )
        )


async def test_cleanup_keeps_a_previously_linked_attachment_after_message_deletion(
    repository: SqlAlchemyMessageRepository, sessions: async_sessionmaker
) -> None:
    deadline = datetime.now(UTC) + timedelta(days=1)
    request = AttachmentClosureRequest(uuid4(), TEST_AUTHOR, "channel", uuid4(), deadline)
    await repository.record_prepared_attachment(
        request.upload_id, TEST_AUTHOR, SCOPE_CHANNEL, request.scope_id, link_before=deadline
    )
    message, _ = await repository.save_if_absent(
        replace(
            _message(uuid4(), channel_id=request.scope_id), attachment_upload_id=request.upload_id
        )
    )
    await repository.mark_deleted(message.id, deleted_by=TEST_AUTHOR, deleted_at=datetime.now(UTC))
    expired = datetime.now(UTC) - timedelta(seconds=1)
    async with sessions.begin() as session:
        await session.execute(
            update(PreparedMessageAttachmentModel)
            .where(PreparedMessageAttachmentModel.upload_id == request.upload_id)
            .values(link_before=expired)
        )
    assert (
        await repository.close_unlinked_attachment(replace(request, eligible_at=expired))
        == "LINKED"
    )


async def test_channel_link_changes_only_when_message_delete_and_outbox_commit(
    sessions: async_sessionmaker, monkeypatch
) -> None:
    repository = SqlAlchemyMessageRepository(sessions, attachment_deletion_enabled=True)
    upload_id, channel_id = uuid4(), uuid4()
    now = datetime.now(UTC)
    await repository.record_prepared_attachment(
        upload_id, TEST_AUTHOR, SCOPE_CHANNEL, channel_id, link_before=now + timedelta(days=1)
    )
    message, _ = await repository.save_if_absent(
        replace(_message(uuid4(), channel_id=channel_id), attachment_upload_id=upload_id)
    )
    secret = "synthetic-channel-link-test-credential"
    monkeypatch.setattr(settings, "internal_service_secret", SecretStr(secret))
    app = FastAPI()
    app.include_router(
        internal_messages_router(lambda: SimpleNamespace(channel_attachment_links=repository))
    )
    path = f"/internal/message-attachments/{upload_id}/channel-link"
    params = {"channelId": str(channel_id)}

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        assert (await client.get(path, params=params)).status_code == 401
        client.headers["Authorization"] = f"Internal {secret}"
        assert (await client.get(path, params=params)).status_code == 204

        class AbortedDeleteSession(AsyncSession):
            async def commit(self) -> None:
                await self.flush()
                assert (await client.get(path, params=params)).status_code == 204
                raise RuntimeError("delete rolled back before commit")

        interrupted = SqlAlchemyMessageRepository(
            async_sessionmaker(sessions.kw["bind"], class_=AbortedDeleteSession),
            attachment_deletion_enabled=True,
        )
        with pytest.raises(RuntimeError, match="rolled back"):
            await interrupted.mark_deleted(message.id, deleted_by=TEST_AUTHOR, deleted_at=now)

        assert (await client.get(path, params=params)).status_code == 204
        obligation = select(AttachmentDeletionModel).where(
            AttachmentDeletionModel.message_id == message.id
        )
        async with sessions() as session:
            assert await session.scalar(obligation) is None

        deleted = await repository.mark_deleted(message.id, deleted_by=TEST_AUTHOR, deleted_at=now)
        assert deleted is not None and deleted.is_deleted
        reply = await client.get(path, params=params)
        assert reply.status_code == 404
        assert reply.headers["Cache-Control"] == "no-store"
        async with sessions() as session:
            queued = await session.scalar(obligation)
            assert queued is not None and queued.upload_id == upload_id


async def test_dm_authority_uses_committed_message_and_conversation_membership(
    repository: SqlAlchemyMessageRepository, sessions: async_sessionmaker, monkeypatch
) -> None:
    conversation = await SqlAlchemyDmConversationRepository(sessions).get_or_create(
        TEST_AUTHOR, OTHER_TEST_AUTHOR, created_at=datetime.now(UTC)
    )
    upload_id = uuid4()
    await repository.record_prepared_attachment(
        upload_id,
        TEST_AUTHOR,
        SCOPE_DM,
        conversation.id,
        link_before=datetime.now(UTC) + timedelta(hours=24),
    )
    secret = "synthetic-dm-authorization-test-credential"
    monkeypatch.setattr(settings, "internal_service_secret", SecretStr(secret))
    app = FastAPI()
    app.include_router(
        internal_messages_router(lambda: SimpleNamespace(direct_attachment_access=repository))
    )
    path = f"/internal/message-attachments/{upload_id}/dm-authorization"
    params = {"conversationId": str(conversation.id), "username": TEST_AUTHOR}

    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://test") as client:
        unauthenticated = await client.get(path, params=params)
        assert unauthenticated.status_code == 401
        client.headers["Authorization"] = f"Internal {secret}"
        pending = await client.get(path, params=params)
        assert pending.status_code == 404

        message, _ = await repository.save_if_absent(
            replace(
                _message(uuid4()),
                scope_type=SCOPE_DM,
                scope_id=conversation.id,
                attachment_upload_id=upload_id,
            )
        )
        for username in (TEST_AUTHOR, OTHER_TEST_AUTHOR):
            reply = await client.get(path, params=params | {"username": username})
            assert reply.status_code == 200
            assert reply.json() == {"message_id": str(message.id)}
            assert reply.headers["Cache-Control"] == "no-store"

        for override in ({"username": "outsider"}, {"conversationId": str(uuid4())}):
            reply = await client.get(path, params=params | override)
            assert reply.status_code == 404

        async with sessions.begin() as session:
            await session.execute(
                update(MessageModel)
                .where(MessageModel.id == message.id)
                .values(attachment_upload_id=None)
            )
        assert (await client.get(path, params=params)).status_code == 404
        async with sessions.begin() as session:
            await session.execute(
                update(MessageModel)
                .where(MessageModel.id == message.id)
                .values(attachment_upload_id=upload_id)
            )
        await repository.mark_deleted(
            message.id, deleted_by=TEST_AUTHOR, deleted_at=datetime.now(UTC)
        )
        deleted = await client.get(path, params=params)
        assert deleted.status_code == 404


@pytest.mark.asyncio
async def test_save_if_absent_inserts_once_and_returns_the_existing_on_conflict(
    repository: SqlAlchemyMessageRepository,
) -> None:
    nonce = uuid4()
    channel_id = uuid4()

    first, created_first = await repository.save_if_absent(_message(nonce, channel_id=channel_id))
    second, created_second = await repository.save_if_absent(
        _message(nonce, channel_id=channel_id, content="otro texto")
    )

    assert created_first is True
    assert created_second is False
    assert first.seq is not None
    assert second.id == first.id
    assert second.seq == first.seq
    assert second.content == "hola"
    history = await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=10)
    assert [message.id for message in history] == [first.id]


@pytest.mark.asyncio
async def test_edit_and_delete_advance_the_change_cursor(
    repository: SqlAlchemyMessageRepository,
) -> None:
    saved = await repository.save(_channel_message(uuid4(), "hola"))
    assert saved.change_seq is not None

    edited = await repository.update_content(
        saved.id,
        content="hola, editado",
        edited_at=datetime.now(UTC),
    )
    assert edited is not None
    assert edited.change_seq is not None
    assert edited.change_seq > saved.change_seq

    deleted = await repository.mark_deleted(
        saved.id,
        deleted_by=TEST_AUTHOR,
        deleted_at=datetime.now(UTC),
    )
    assert deleted is not None
    assert deleted.change_seq is not None
    assert deleted.change_seq > edited.change_seq


@pytest.mark.asyncio
async def test_list_changes_by_scope_returns_new_messages_and_old_edits(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    first = await repository.save(_channel_message(channel_id, "viejo"))
    second = await repository.save(_channel_message(channel_id, "otro"))
    after_seq = max(first.seq or 0, second.seq or 0)
    after_change_seq = max(first.change_seq or 0, second.change_seq or 0)

    edited = await repository.update_content(
        first.id,
        content="editado",
        edited_at=datetime.now(UTC),
    )
    new = await repository.save(_channel_message(channel_id, "nuevo"))
    assert edited is not None

    changes = await repository.list_changes_by_scope(
        SCOPE_CHANNEL,
        channel_id,
        after_seq=after_seq,
        after_change_seq=after_change_seq,
        limit=10,
    )

    assert [message.id for message in changes] == [edited.id, new.id]
    assert changes[0].content == "editado"
    assert changes[1].content == "nuevo"


@pytest.mark.asyncio
async def test_list_changes_by_scope_returns_old_tombstones(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    first = await repository.save(_channel_message(channel_id, "se va"))
    second = await repository.save(_channel_message(channel_id, "queda"))
    after_seq = max(first.seq or 0, second.seq or 0)
    after_change_seq = max(first.change_seq or 0, second.change_seq or 0)

    deleted = await repository.mark_deleted(
        first.id,
        deleted_by=TEST_AUTHOR,
        deleted_at=datetime.now(UTC),
    )
    assert deleted is not None

    changes = await repository.list_changes_by_scope(
        SCOPE_CHANNEL,
        channel_id,
        after_seq=after_seq,
        after_change_seq=after_change_seq,
        limit=10,
    )

    assert [message.id for message in changes] == [deleted.id]
    assert changes[0].is_deleted is True


@pytest.mark.asyncio
async def test_find_by_author_and_nonce_returns_the_saved_message(
    repository: SqlAlchemyMessageRepository,
) -> None:
    nonce = uuid4()
    saved = await repository.save(_message(nonce))

    found = await repository.find_by_author_and_nonce(TEST_AUTHOR, nonce)

    assert found == saved
    assert await repository.find_by_author_and_nonce(TEST_AUTHOR, uuid4()) is None


@pytest.mark.asyncio
async def test_save_if_absent_handles_concurrent_inserts(
    repository: SqlAlchemyMessageRepository,
) -> None:
    nonce = uuid4()
    channel_id = uuid4()

    results = await asyncio.gather(
        repository.save_if_absent(_message(nonce, channel_id=channel_id)),
        repository.save_if_absent(_message(nonce, channel_id=channel_id)),
    )

    assert sorted(created for _, created in results) == [False, True]
    assert len({message.id for message, _ in results}) == 1
    history = await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=10)
    assert len(history) == 1


@pytest.mark.asyncio
async def test_save_if_absent_returns_the_existing_message_from_another_channel(
    repository: SqlAlchemyMessageRepository,
) -> None:
    nonce = uuid4()
    first_channel = uuid4()
    other_channel = uuid4()

    first, created_first = await repository.save_if_absent(
        _message(nonce, channel_id=first_channel)
    )
    existing, created_second = await repository.save_if_absent(
        _message(nonce, channel_id=other_channel)
    )

    assert created_first is True
    assert created_second is False
    assert existing.id == first.id
    assert existing.scope_id == first_channel
    assert await repository.list_by_scope(SCOPE_CHANNEL, other_channel, limit=10) == []


@pytest.mark.asyncio
async def test_list_by_scope_pages_ascending_with_cursors(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    saved = [await repository.save(_channel_message(channel_id, f"m{i}")) for i in range(3)]
    sequences = [message.seq for message in saved]

    latest = await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=2)
    assert [message.seq for message in latest] == sequences[1:]
    assert [message.content for message in latest] == ["m1", "m2"]

    older = await repository.list_by_scope(SCOPE_CHANNEL, channel_id, before=sequences[2], limit=1)
    assert [message.seq for message in older] == [sequences[1]]

    newer = await repository.list_by_scope(SCOPE_CHANNEL, channel_id, after=sequences[0], limit=10)
    assert [message.seq for message in newer] == sequences[1:]


@pytest.mark.asyncio
async def test_list_by_scope_filters_or_includes_tombstones(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    await repository.save(_channel_message(channel_id, "visible"))
    deleted = await repository.save(_channel_message(channel_id, "borrado", deleted=True))

    history = await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=10)
    assert [message.content for message in history] == ["visible"]

    delta = await repository.list_by_scope(
        SCOPE_CHANNEL,
        channel_id,
        after=0,
        limit=10,
        include_deleted=True,
    )
    assert [message.content for message in delta] == ["visible", "borrado"]
    assert any(message.id == deleted.id and message.is_deleted for message in delta)


@pytest.mark.asyncio
async def test_search_by_scope_ids_filters_text_author_and_deleted_messages(
    repository: SqlAlchemyMessageRepository,
) -> None:
    first_channel = uuid4()
    second_channel = uuid4()
    other_channel = uuid4()
    await repository.save(_channel_message(first_channel, "Hola Mundo"))
    await repository.save(_channel_message(second_channel, "hola desde el otro canal"))
    await repository.save(_channel_message(other_channel, "hola fuera del servidor"))
    await repository.save(_channel_message(first_channel, "hola borrado", deleted=True))
    other_author = Message(
        id=uuid4(),
        scope_type=SCOPE_CHANNEL,
        scope_id=first_channel,
        author_username=OTHER_TEST_AUTHOR,
        content="hola de otro autor",
        created_at=datetime.now(UTC),
        nonce=uuid4(),
    )
    await repository.save(other_author)

    results = await repository.search_by_scope_ids(
        SCOPE_CHANNEL,
        [first_channel, second_channel],
        query="HOLA",
        limit=10,
    )
    total = await repository.count_by_scope_ids(
        SCOPE_CHANNEL,
        [first_channel, second_channel],
        query="HOLA",
    )
    assert total == 3
    assert [message.content for message in results] == [
        "hola de otro autor",
        "hola desde el otro canal",
        "Hola Mundo",
    ]

    filtered = await repository.search_by_scope_ids(
        SCOPE_CHANNEL,
        [first_channel, second_channel],
        query="hola",
        author=TEST_AUTHOR,
        limit=10,
    )
    assert [message.content for message in filtered] == ["hola desde el otro canal", "Hola Mundo"]


@pytest.mark.asyncio
async def test_search_by_scope_ids_applies_limit_and_offset(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    for index in range(4):
        await repository.save(_channel_message(channel_id, f"hola {index}"))

    first_page = await repository.search_by_scope_ids(
        SCOPE_CHANNEL, [channel_id], query="hola", limit=2
    )
    second_page = await repository.search_by_scope_ids(
        SCOPE_CHANNEL, [channel_id], query="hola", limit=2, offset=2
    )

    assert [message.content for message in first_page] == ["hola 3", "hola 2"]
    assert [message.content for message in second_page] == ["hola 1", "hola 0"]


@pytest.mark.asyncio
async def test_search_by_scope_ids_without_scopes_returns_empty(
    repository: SqlAlchemyMessageRepository,
) -> None:
    assert await repository.search_by_scope_ids(SCOPE_CHANNEL, [], query="hola", limit=10) == []


@pytest.mark.asyncio
async def test_find_by_id_and_mark_deleted(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    saved = await repository.save(_channel_message(channel_id, "hola"))
    deleted_at = datetime.now(UTC)

    found = await repository.find_by_id(saved.id)
    assert found is not None
    assert found.id == saved.id
    assert found.is_deleted is False

    marked = await repository.mark_deleted(
        saved.id,
        deleted_by=TEST_AUTHOR,
        deleted_at=deleted_at,
    )

    assert marked is not None
    assert marked.is_deleted is True
    assert marked.deleted_by == TEST_AUTHOR
    assert marked.deleted_at == deleted_at
    assert [
        message.content
        for message in await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=10)
    ] == []


@pytest.mark.asyncio
async def test_update_content_marks_the_edition_and_keeps_the_sequence(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    saved = await repository.save(_channel_message(channel_id, "hola"))
    edited_at = datetime.now(UTC)

    edited = await repository.update_content(saved.id, content="hola, che", edited_at=edited_at)

    assert edited is not None
    assert edited.content == "hola, che"
    assert edited.edited_at == edited_at
    assert edited.seq == saved.seq
    assert [
        message.content
        for message in await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=10)
    ] == ["hola, che"]


@pytest.mark.asyncio
async def test_find_by_id_unknown_returns_none(
    repository: SqlAlchemyMessageRepository,
) -> None:
    assert await repository.find_by_id(uuid4()) is None
    assert (
        await repository.mark_deleted(uuid4(), deleted_by=TEST_AUTHOR, deleted_at=datetime.now(UTC))
        is None
    )
    assert (
        await repository.update_content(uuid4(), content="hola", edited_at=datetime.now(UTC))
        is None
    )


@pytest.mark.asyncio
async def test_latest_by_scope_returns_the_last_visible_message_per_scope(
    repository: SqlAlchemyMessageRepository,
) -> None:
    first_channel = uuid4()
    second_channel = uuid4()
    await repository.save(_channel_message(first_channel, "viejo"))
    latest_first = await repository.save(_channel_message(first_channel, "nuevo"))
    await repository.save(_channel_message(first_channel, "borrado", deleted=True))
    latest_second = await repository.save(_channel_message(second_channel, "otro"))

    latest = await repository.latest_by_scope(SCOPE_CHANNEL, [first_channel, second_channel])

    assert latest[first_channel].id == latest_first.id
    assert latest[second_channel].id == latest_second.id


@pytest.mark.asyncio
async def test_unread_counts_support_empty_and_non_empty_read_positions(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    first = await repository.save(_channel_message(channel_id, "uno"))
    await repository.save(_channel_message(channel_id, "dos"))

    assert await repository.unread_counts_by_scope(SCOPE_CHANNEL, "otro", [channel_id], {}) == {
        channel_id: 2
    }
    assert await repository.unread_counts_by_scope(
        SCOPE_CHANNEL, "otro", [channel_id], {channel_id: first.seq}
    ) == {channel_id: 1}


@pytest.mark.asyncio
async def test_last_seq_by_scope_ignores_deleted_messages_and_the_excluded_author(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    empty_channel_id = uuid4()
    first = await repository.save(_channel_message(channel_id, "primero"))
    await repository.save(_channel_message(channel_id, "borrado", deleted=True))

    last = await repository.last_seq_by_scope(SCOPE_CHANNEL, [channel_id, empty_channel_id])
    assert last == {channel_id: first.seq}

    excluded = await repository.last_seq_by_scope(
        SCOPE_CHANNEL, [channel_id], exclude_author=TEST_AUTHOR
    )
    assert excluded == {}
    assert await repository.last_seq_by_scope(SCOPE_CHANNEL, []) == {}


@pytest.mark.asyncio
async def test_mark_scope_deleted_and_purge_removes_only_the_channel_including_tombstones(
    repository: SqlAlchemyMessageRepository,
    sessions: async_sessionmaker,
) -> None:
    channel_id = uuid4()
    other_channel_id = uuid4()
    await repository.save(_channel_message(channel_id, "uno"))
    await repository.save(_channel_message(channel_id, "dos", deleted=True))
    await repository.save(_channel_message(other_channel_id, "otro canal"))

    deleted = await repository.mark_scope_deleted_and_purge(SCOPE_CHANNEL, channel_id)

    assert deleted == 2
    assert await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=10) == []
    remaining = await repository.list_by_scope(SCOPE_CHANNEL, other_channel_id, limit=10)
    assert [message.content for message in remaining] == ["otro canal"]
    assert await repository.mark_scope_deleted_and_purge(SCOPE_CHANNEL, channel_id) == 0
    async with sessions() as session:
        deleted_at = await session.scalar(
            select(ScopeGuardModel.deleted_at).where(
                ScopeGuardModel.scope_type == SCOPE_CHANNEL,
                ScopeGuardModel.scope_id == channel_id,
            )
        )
    assert deleted_at is not None


@pytest.mark.asyncio
async def test_save_channel_message_if_absent_rejects_a_purged_channel(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    await repository.mark_scope_deleted_and_purge(SCOPE_CHANNEL, channel_id)

    with pytest.raises(ChannelNotFoundError):
        await repository.save_channel_message_if_absent(_channel_message(channel_id, "tarde"))


@pytest.mark.asyncio
async def test_mark_scope_deleted_and_purge_waits_for_an_in_flight_channel_insert(
    repository: SqlAlchemyMessageRepository,
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    channel_id = uuid4()
    message = _channel_message(channel_id, "en vuelo")
    inserted = asyncio.Event()
    release = asyncio.Event()
    original_insert_mentions = message_repository_module._insert_mentions

    async def paused_insert_mentions(*args, **kwargs):
        inserted.set()
        await release.wait()
        return await original_insert_mentions(*args, **kwargs)

    monkeypatch.setattr(
        message_repository_module,
        "_insert_mentions",
        paused_insert_mentions,
    )

    send = asyncio.create_task(repository.save_channel_message_if_absent(message))
    await asyncio.wait_for(inserted.wait(), 1)

    purge = asyncio.create_task(repository.mark_scope_deleted_and_purge(SCOPE_CHANNEL, channel_id))
    await asyncio.sleep(0.05)
    assert not purge.done()

    release.set()
    saved, created = await send
    assert created is True
    assert await purge == 1
    assert await repository.list_by_scope(SCOPE_CHANNEL, channel_id, limit=10) == []
    assert await repository.find_by_id(saved.id) is None


@pytest.mark.asyncio
async def test_unread_mention_counts_are_grouped_and_respect_the_read_position(
    repository: SqlAlchemyMessageRepository,
) -> None:
    channel_id = uuid4()
    other_channel_id = uuid4()
    first = replace(
        _message(uuid4(), channel_id=channel_id),
        mentions=(MentionToken(kind="user", target="lucia"),),
        mention_recipients=("lucia",),
    )
    second = replace(
        _message(uuid4(), channel_id=channel_id),
        mentions=(MentionToken(kind="role", target="Moderador"),),
        mention_recipients=("lucia",),
    )
    other = replace(
        _message(uuid4(), channel_id=other_channel_id),
        mentions=(MentionToken(kind="user", target="lucia"),),
        mention_recipients=("lucia",),
    )
    first_saved, _ = await repository.save_if_absent(first)
    await repository.save_if_absent(second)
    await repository.save_if_absent(other)

    counts = await repository.unread_mention_counts("lucia", {channel_id: 0, other_channel_id: 0})
    after_first = await repository.unread_mention_counts(
        "lucia", {channel_id: first_saved.seq or 0, other_channel_id: 0}
    )

    assert counts == {channel_id: 2, other_channel_id: 1}
    assert after_first == {channel_id: 1, other_channel_id: 1}
