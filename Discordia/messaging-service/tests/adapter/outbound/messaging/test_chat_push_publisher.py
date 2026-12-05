from dataclasses import replace
from datetime import UTC, datetime
from unittest.mock import AsyncMock
from uuid import UUID, uuid4

import pytest

from app.adapter.messaging.topology import chat_push_exchange
from app.adapter.outbound.messaging.chat_push_publisher import RabbitChatPushPublisher
from app.application.model.message import SCOPE_CHANNEL, SCOPE_DM, Message
from app.application.port.inbound.channel_messaging import SendChannelMessageCommand
from app.application.port.inbound.direct_messages import SendDirectMessageCommand
from app.application.service.send_channel_message import SendChannelMessageService
from app.application.service.send_direct_message import SendDirectMessageService
from app.core.config import Settings
from tests.support import (
    FakeChannelAccess,
    FakeDmConversationRepository,
    FakeDmPolicy,
    FakeMentionDirectory,
    FakeMessageRepository,
    RecordingPublisher,
    channel_access,
    mention_directory,
    stored_message,
)

NOW = datetime(2026, 11, 12, tzinfo=UTC)


@pytest.mark.parametrize("direct", [False, True])
async def test_attachment_only_push_has_a_generic_preview(direct: bool) -> None:
    broker = AsyncMock()
    publisher = RabbitChatPushPublisher(broker, chat_push_exchange())
    message = replace(
        stored_message(seq=1, channel_id=uuid4(), content=""),
        scope_type=SCOPE_DM if direct else SCOPE_CHANNEL,
        attachment_upload_id=uuid4(),
        attachment_filename="privado.pdf",
    )
    if direct:
        await publisher.direct_message_created(message, recipient_username="mateo")
    else:
        await publisher.channel_message_created(message, server_id=uuid4())
    assert broker.publish.await_args.args[0]["contentSlice"] == "Archivo adjunto"


def test_chat_push_is_opt_in(monkeypatch):
    monkeypatch.delenv("CHAT_PUSH_EVENTS_ENABLED", raising=False)
    assert Settings(_env_file=None).chat_push_events_enabled
    monkeypatch.setenv("CHAT_PUSH_EVENTS_ENABLED", "false")
    assert not Settings(_env_file=None).chat_push_events_enabled


async def test_new_dm_publishes_once_to_the_recipient_after_saving():
    repository = FakeMessageRepository()
    realtime = RecordingPublisher()
    broker = AsyncMock()
    exchange = chat_push_exchange()
    service = SendDirectMessageService(
        repository,
        FakeDmConversationRepository(),
        FakeDmPolicy(),
        realtime,
        max_length=2000,
        clock=lambda: NOW,
        chat_push=RabbitChatPushPublisher(broker, exchange),
    )

    async def observe(*_args, **_kwargs):
        assert len(repository.saved) == 1
        assert len(realtime.dm_published) == 1

    broker.publish.side_effect = observe
    content = "🙂" * 41 + "private suffix"
    command = SendDirectMessageCommand("Bruno", " Ana.Lopez ", content, uuid4())
    message = await service.execute(command)
    assert await service.execute(command) == message
    assert message.content == content
    broker.publish.assert_awaited_once()
    call = broker.publish.await_args
    payload = call.args[0]
    UUID(payload["eventId"])
    assert payload == {
        "eventId": payload["eventId"],
        "messageId": str(message.id),
        "occurredAt": "2026-11-12T00:00:00Z",
        "authorUsername": "bruno",
        "recipientUsername": "ana.lopez",
        "conversationId": str(message.scope_id),
        "scope": SCOPE_DM,
        "contentSlice": "🙂" * 40,
    }
    assert exchange.name == "notifications.message.created.v1"
    assert exchange.type.value == "topic"
    assert call.kwargs["exchange"] == exchange
    assert call.kwargs["routing_key"] == "message.notification.dm.YW5hLmxvcGV6.v1"
    assert call.kwargs["mandatory"] is False
    assert call.kwargs["persist"] is False


async def test_new_channel_message_uses_server_from_authorization():
    broker = AsyncMock()
    access = channel_access()
    repository = FakeMessageRepository()
    realtime = RecordingPublisher()
    service = SendChannelMessageService(
        repository,
        FakeChannelAccess(access),
        FakeMentionDirectory(mention_directory(members={"lucia": (), "mateo": ()})),
        realtime,
        max_length=2000,
        clock=lambda: NOW,
        chat_push=RabbitChatPushPublisher(broker, chat_push_exchange()),
    )
    command = SendChannelMessageCommand(access.channel_id, "lucia", "hola @mateo", uuid4())
    message = await service.execute(command)
    assert await service.execute(command) == message
    assert realtime.mentions == [(message, ("mateo",), access.server_id)]
    broker.publish.assert_awaited_once()
    call = broker.publish.await_args
    assert call.kwargs["routing_key"] == (
        f"message.notification.server.{access.server_id}.canal.{access.channel_id}.v1"
    )
    payload = call.args[0]
    assert payload["messageId"] == str(message.id)
    assert payload["serverId"] == str(access.server_id)
    assert payload["channelId"] == str(access.channel_id)
    assert payload["scope"] == SCOPE_CHANNEL
    assert payload["contentSlice"] == "hola @mateo"
    assert "recipientUsername" not in payload


@pytest.mark.parametrize("fails_at", ["store", "broker"])
async def test_failed_save_skips_push_and_failed_publish_keeps_saved_dm(fails_at):
    repository = FakeMessageRepository()
    broker = AsyncMock()
    service = SendDirectMessageService(
        repository,
        FakeDmConversationRepository(),
        FakeDmPolicy(),
        RecordingPublisher(),
        max_length=2000,
        chat_push=RabbitChatPushPublisher(broker, chat_push_exchange()),
    )
    command = SendDirectMessageCommand("lucia", "mateo", "hola", uuid4())
    if fails_at == "store":
        repository.save_if_absent = AsyncMock(side_effect=RuntimeError("database unavailable"))
        with pytest.raises(RuntimeError, match="database unavailable"):
            await service.execute(command)
        broker.publish.assert_not_awaited()
    else:
        broker.publish.side_effect = TimeoutError()
        message = await service.execute(command)
        assert repository.saved == [message]
        broker.publish.assert_awaited_once()


async def test_incompatible_username_is_skipped_without_affecting_messages():
    broker = AsyncMock()
    publisher = RabbitChatPushPublisher(broker, chat_push_exchange())
    message = Message(uuid4(), SCOPE_DM, uuid4(), "lucia", "hola", NOW)
    await publisher.direct_message_created(message, recipient_username="ana*lopez")
    broker.publish.assert_not_awaited()
