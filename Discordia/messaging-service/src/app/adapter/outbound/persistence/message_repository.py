from collections.abc import Collection, Mapping
from dataclasses import replace
from datetime import datetime
from uuid import UUID, uuid4

from sqlalchemy import Select, case, delete, func, literal, or_, select, update
from sqlalchemy.dialects.postgresql import distinct_on, insert
from sqlalchemy.exc import SQLAlchemyError
from sqlalchemy.ext.asyncio import AsyncSession, async_sessionmaker

from app.adapter.outbound.persistence.models import (
    AttachmentDeletionModel,
    DmConversationModel,
    MessageMentionModel,
    MessageMentionRecipientModel,
    MessageModel,
    MessageReactionModel,
    PreparedMessageAttachmentModel,
    ScopeGuardModel,
)
from app.application.errors import (
    AttachmentUnavailableError,
    ChannelNotFoundError,
    InvalidMessageContentError,
    MessagePersistenceError,
)
from app.application.model.mentions import MentionToken
from app.application.model.message import SCOPE_CHANNEL, SCOPE_DM, Message, MessageReaction
from app.application.port.outbound.message_upload import (
    AttachmentClosureRequest,
    AttachmentClosureResult,
    AttachmentConfirmationResult,
)
from app.core.logging import get_logger

log = get_logger()


def _to_domain(
    model: MessageModel,
    mentions: tuple[MentionToken, ...] = (),
    reactions: tuple[MessageReaction, ...] = (),
) -> Message:
    attachment = (
        model.prepared_attachment if model.attachment_upload_id and not model.deleted_at else None
    )
    return Message(
        id=model.id,
        scope_type=model.scope_type,
        scope_id=model.scope_id,
        author_username=model.author_username,
        content=model.content,
        created_at=model.created_at,
        seq=model.seq,
        change_seq=model.change_seq,
        edited_at=model.edited_at,
        deleted_at=model.deleted_at,
        deleted_by=model.deleted_by,
        nonce=model.nonce,
        mentions=mentions,
        reactions=reactions,
        attachment_upload_id=model.attachment_upload_id,
        attachment_filename=attachment.filename if attachment is not None else None,
        attachment_confirmed=attachment is not None and attachment.confirmed_generation is not None,
    )


def _values(message: Message) -> dict[str, object]:
    if not message.content.strip() and message.attachment_upload_id is None:
        raise InvalidMessageContentError("El mensaje no puede estar vacío")
    # `seq` no se asigna: lo genera el BIGSERIAL de PostgreSQL y vuelve por RETURNING.
    return {
        "id": message.id,
        "scope_type": message.scope_type,
        "scope_id": message.scope_id,
        "author_username": message.author_username,
        "content": message.content,
        "created_at": message.created_at,
        "edited_at": message.edited_at,
        "deleted_at": message.deleted_at,
        "deleted_by": message.deleted_by,
        "nonce": message.nonce,
    }


def _to_model(message: Message) -> MessageModel:
    return MessageModel(**_values(message))


async def _next_change_seq(session: AsyncSession) -> int:
    """Avanza la secuencia global de mensajes y devuelve el próximo cursor de cambio."""
    value = await session.scalar(select(func.nextval("messages_seq_seq")))
    if value is None:
        raise MessagePersistenceError("No se pudo generar el cursor de cambio")
    return int(value)


async def _ensure_scope_is_alive(session: AsyncSession, scope_type: str, scope_id: UUID) -> None:
    """Crea la guarda si falta y la bloquea para que la purga no se cruce.

    El INSERT ... ON CONFLICT cierra la carrera entre dos primeros envíos (o entre un envío y
    una baja que todavía no creó la fila). El FOR SHARE permite que varios envíos del mismo
    canal sigan en paralelo, pero obliga a la purga a esperar a que terminen.
    """
    guard = ScopeGuardModel
    await session.execute(
        insert(guard)
        .values(scope_type=scope_type, scope_id=scope_id)
        .on_conflict_do_nothing(index_elements=[guard.scope_type, guard.scope_id])
    )
    deleted_at = await session.scalar(
        select(guard.deleted_at)
        .where(guard.scope_type == scope_type, guard.scope_id == scope_id)
        .with_for_update(read=True)
    )
    if deleted_at is not None:
        raise ChannelNotFoundError("El canal ya no existe")


async def _load_mentions(
    session: AsyncSession, message_ids: Collection[UUID]
) -> dict[UUID, tuple[MentionToken, ...]]:
    if not message_ids:
        return {}
    statement = (
        select(
            MessageMentionModel.message_id,
            MessageMentionModel.kind,
            MessageMentionModel.target,
        )
        .where(MessageMentionModel.message_id.in_(message_ids))
        .order_by(
            MessageMentionModel.message_id,
            MessageMentionModel.kind,
            MessageMentionModel.target,
        )
    )
    grouped: dict[UUID, list[MentionToken]] = {}
    for message_id, kind, target in (await session.execute(statement)).all():
        grouped.setdefault(message_id, []).append(MentionToken(kind=kind, target=target))
    return {message_id: tuple(tokens) for message_id, tokens in grouped.items()}


async def _insert_mentions(
    session: AsyncSession,
    message_id: UUID,
    seq: int | None,
    tokens: tuple[MentionToken, ...],
    recipients: tuple[str, ...],
) -> None:
    if tokens:
        await session.execute(
            insert(MessageMentionModel)
            .values(
                [
                    {"message_id": message_id, "kind": token.kind, "target": token.target}
                    for token in tokens
                ]
            )
            .on_conflict_do_nothing()
        )
    if recipients and seq is not None:
        await session.execute(
            insert(MessageMentionRecipientModel)
            .values(
                [
                    {"message_id": message_id, "seq": seq, "username": username}
                    for username in recipients
                ]
            )
            .on_conflict_do_nothing()
        )


async def _replace_mentions(
    session: AsyncSession,
    message_id: UUID,
    seq: int | None,
    tokens: tuple[MentionToken, ...],
    recipients: tuple[str, ...],
) -> None:
    await session.execute(
        delete(MessageMentionModel).where(MessageMentionModel.message_id == message_id)
    )
    await session.execute(
        delete(MessageMentionRecipientModel).where(
            MessageMentionRecipientModel.message_id == message_id
        )
    )
    await _insert_mentions(session, message_id, seq, tokens, recipients)


class SqlAlchemyMessageRepository:
    """Implementación PostgreSQL del puerto de mensajes."""

    def __init__(
        self,
        sessions: async_sessionmaker[AsyncSession],
        *,
        attachment_deletion_enabled: bool = False,
    ) -> None:
        self._sessions = sessions
        self._attachment_deletion_enabled = attachment_deletion_enabled

    async def has_active_channel_attachment(self, upload_id: UUID, channel_id: UUID) -> bool:
        async with self._sessions() as session:
            return (
                await session.scalar(
                    select(MessageModel.id).where(
                        MessageModel.attachment_upload_id == upload_id,
                        MessageModel.scope_type == SCOPE_CHANNEL,
                        MessageModel.scope_id == channel_id,
                        MessageModel.deleted_at.is_(None),
                    )
                )
                is not None
            )

    async def find_readable_attachment_message(
        self, upload_id: UUID, conversation_id: UUID, username: str
    ) -> UUID | None:
        actor = username.strip().lower()
        conversation = DmConversationModel
        statement = (
            select(MessageModel.id)
            .join(conversation, conversation.id == MessageModel.scope_id)
            .where(
                MessageModel.attachment_upload_id == upload_id,
                MessageModel.scope_type == SCOPE_DM,
                MessageModel.scope_id == conversation_id,
                MessageModel.deleted_at.is_(None),
                or_(conversation.user_low == actor, conversation.user_high == actor),
            )
        )
        async with self._sessions() as session:
            return await session.scalar(statement)

    async def record_prepared_attachment(
        self,
        upload_id: UUID,
        author: str,
        scope_type: str,
        scope_id: UUID,
        *,
        link_before: datetime,
        filename: str | None = None,
    ) -> None:
        attachment = PreparedMessageAttachmentModel
        try:
            async with self._sessions() as session:
                await session.execute(
                    insert(attachment)
                    .values(
                        upload_id=upload_id,
                        author_username=author,
                        scope_type=scope_type,
                        scope_id=scope_id,
                        link_before=link_before,
                        filename=filename,
                    )
                    .on_conflict_do_nothing(index_elements=[attachment.upload_id])
                )
                existing = await session.get(attachment, upload_id, with_for_update=True)
                if (
                    existing is None
                    or existing.cleanup_closed
                    or (existing.author_username, existing.scope_type, existing.scope_id)
                    != (author, scope_type, scope_id)
                    or (filename is not None and existing.filename not in (None, filename))
                ):
                    raise AttachmentUnavailableError("El adjunto no corresponde al envío")
                if existing.link_before is None:
                    existing.link_before = link_before
                if existing.filename is None:
                    existing.filename = filename
                await session.commit()
        except SQLAlchemyError as error:
            raise MessagePersistenceError(
                "No se pudo registrar la preparación del adjunto"
            ) from error

    async def confirm_attachment(
        self, upload_id: UUID, generation: int, confirmed_at: datetime
    ) -> AttachmentConfirmationResult:
        async with self._sessions.begin() as session:
            attachment = await session.get(
                PreparedMessageAttachmentModel, upload_id, with_for_update=True
            )
            if attachment is None:
                return "MISSING"
            if attachment.cleanup_closed or attachment.replay_closed:
                return "IGNORED"
            if attachment.consumed:
                active_message = await session.scalar(
                    select(MessageModel.id)
                    .where(
                        MessageModel.attachment_upload_id == upload_id,
                        MessageModel.deleted_at.is_(None),
                    )
                    .with_for_update()
                )
                if active_message is None:
                    return "IGNORED"
            if attachment.confirmed_generation is not None:
                if (attachment.confirmed_generation, attachment.confirmed_at) == (
                    generation,
                    confirmed_at,
                ):
                    return "DUPLICATE"
                return "CONFLICT"
            attachment.confirmed_generation = generation
            attachment.confirmed_at = confirmed_at
            return "APPLIED"

    async def close_unlinked_attachment(
        self, request: AttachmentClosureRequest
    ) -> AttachmentClosureResult:
        attachment = PreparedMessageAttachmentModel
        async with self._sessions.begin() as session:
            now = (await session.execute(select(func.statement_timestamp()))).scalar_one()
            if request.eligible_at > now:
                return "NOT_DUE"

            # Una preparación que llegue después también debe encontrar la marca de cierre.
            await session.execute(
                insert(attachment)
                .values(
                    upload_id=request.upload_id,
                    author_username=request.actor_id,
                    scope_type=request.scope_type,
                    scope_id=request.scope_id,
                    link_before=request.eligible_at,
                    cleanup_closed=True,
                )
                .on_conflict_do_nothing(index_elements=[attachment.upload_id])
            )
            current = (
                await session.execute(
                    select(attachment)
                    .where(attachment.upload_id == request.upload_id)
                    .with_for_update()
                )
            ).scalar_one()
            if (current.author_username, current.scope_type, current.scope_id) != (
                request.actor_id,
                request.scope_type,
                request.scope_id,
            ) or (current.link_before is not None and current.link_before != request.eligible_at):
                return "CONFLICT"
            if current.consumed:
                return "LINKED"
            current.link_before = request.eligible_at
            current.cleanup_closed = True
            return "CLOSED"

    @staticmethod
    async def _attach(session: AsyncSession, model: MessageModel, message: Message) -> None:
        if message.attachment_upload_id is None:
            return
        attachment = PreparedMessageAttachmentModel
        claimed = await session.scalar(
            update(attachment)
            .where(
                attachment.upload_id == message.attachment_upload_id,
                attachment.author_username == message.author_username,
                attachment.scope_type == message.scope_type,
                attachment.scope_id == message.scope_id,
                attachment.consumed.is_(False),
                attachment.cleanup_closed.is_(False),
                or_(
                    attachment.link_before.is_(None),
                    attachment.link_before > func.statement_timestamp(),
                ),
            )
            .values(consumed=True)
            .returning(attachment)
        )
        if claimed is None:
            raise AttachmentUnavailableError("El adjunto no está disponible para este envío")
        model.attachment_upload_id = claimed.upload_id
        model.prepared_attachment = claimed

    async def save(self, message: Message) -> Message:
        async with self._sessions() as session:
            model = _to_model(message)
            session.add(model)
            await session.flush()
            await session.refresh(model)
            await self._attach(session, model, message)
            await _insert_mentions(
                session, model.id, model.seq, message.mentions, message.mention_recipients
            )
            saved = replace(
                _to_domain(model),
                mentions=message.mentions,
                mention_recipients=message.mention_recipients,
            )
            await session.commit()
            return saved

    async def save_if_absent(self, message: Message) -> tuple[Message, bool]:
        return await self._save_if_absent(message, guard_scope=False)

    async def save_channel_message_if_absent(self, message: Message) -> tuple[Message, bool]:
        """Inserta un mensaje de canal solo si la purga no lo eliminó antes.

        La guarda y el insert comparten la misma transacción: o el mensaje queda visible y la
        purga posterior lo borra, o la purga ya marcó el canal y el envío se rechaza.
        """
        return await self._save_if_absent(message, guard_scope=True)

    async def _save_if_absent(self, message: Message, *, guard_scope: bool) -> tuple[Message, bool]:
        try:
            for _ in range(2):
                async with self._sessions() as session:
                    if guard_scope:
                        await _ensure_scope_is_alive(session, message.scope_type, message.scope_id)
                    statement = (
                        insert(MessageModel)
                        .values(**_values(message))
                        .on_conflict_do_nothing(
                            index_elements=[
                                MessageModel.author_username,
                                MessageModel.nonce,
                            ]
                        )
                        .returning(MessageModel)
                    )
                    inserted = (await session.scalars(statement)).one_or_none()
                    if inserted is not None:
                        await self._attach(session, inserted, message)
                        await _insert_mentions(
                            session,
                            inserted.id,
                            inserted.seq,
                            message.mentions,
                            message.mention_recipients,
                        )
                        saved = replace(
                            _to_domain(inserted),
                            mentions=message.mentions,
                            mention_recipients=message.mention_recipients,
                        )
                        await session.commit()
                        return saved, True

                    # El conflicto esperó a la transacción ganadora. Se reinicia la transacción
                    # para que el SELECT vea su commit incluso con un isolation más estricto.
                    await session.rollback()
                    existing = await session.scalar(
                        select(MessageModel).where(
                            MessageModel.author_username == message.author_username,
                            MessageModel.nonce == message.nonce,
                        )
                    )
                    if existing is not None:
                        mentions = await _load_mentions(session, [existing.id])
                        return (
                            replace(
                                _to_domain(existing),
                                mentions=mentions.get(existing.id, ()),
                            ),
                            False,
                        )
        except SQLAlchemyError as error:
            log.error(
                "message_persist_failed",
                author_username=message.author_username,
                nonce=str(message.nonce),
                exc_info=True,
            )
            raise MessagePersistenceError("No se pudo guardar el mensaje") from error

        raise MessagePersistenceError("No se pudo resolver el mensaje idempotente")

    async def find_by_author_and_nonce(
        self,
        author_username: str,
        nonce: UUID,
    ) -> Message | None:
        async with self._sessions() as session:
            model = await session.scalar(
                select(MessageModel).where(
                    MessageModel.author_username == author_username,
                    MessageModel.nonce == nonce,
                )
            )
            return None if model is None else _to_domain(model)

    async def find_by_id(self, message_id: UUID) -> Message | None:
        async with self._sessions() as session:
            model = await session.get(MessageModel, message_id)
            if model is None:
                return None
            mentions = await _load_mentions(session, [model.id])
            reactions = await self._list_reactions(session, [model.id])
            return replace(
                _to_domain(model),
                mentions=mentions.get(model.id, ()),
                reactions=reactions.get(model.id, ()),
            )

    async def update_content(
        self,
        message_id: UUID,
        *,
        content: str,
        edited_at: datetime,
        mentions: tuple[MentionToken, ...] = (),
        mention_recipients: tuple[str, ...] = (),
    ) -> Message | None:
        async with self._sessions() as session:
            model = await session.get(MessageModel, message_id, with_for_update=True)
            if model is None or model.deleted_at is not None:
                return None
            if not content.strip() and model.attachment_upload_id is None:
                raise InvalidMessageContentError("El mensaje no puede estar vacío")
            model.content = content
            model.edited_at = edited_at
            model.change_seq = await _next_change_seq(session)
            await session.flush()
            await _replace_mentions(session, model.id, model.seq, mentions, mention_recipients)
            await session.commit()
            await session.refresh(model)
            reactions = await self._list_reactions(session, [model.id])
            return replace(
                _to_domain(model),
                mentions=mentions,
                mention_recipients=mention_recipients,
                reactions=reactions.get(model.id, ()),
            )

    async def mark_deleted(
        self,
        message_id: UUID,
        *,
        deleted_by: str,
        deleted_at: datetime,
    ) -> Message | None:
        async with self._sessions() as session:
            model = await session.get(MessageModel, message_id, with_for_update=True)
            if model is None:
                return None
            if model.deleted_at is not None:
                return _to_domain(model)
            model.deleted_at = deleted_at
            model.deleted_by = deleted_by
            model.change_seq = await _next_change_seq(session)
            if self._attachment_deletion_enabled and model.attachment_upload_id is not None:
                session.add(
                    AttachmentDeletionModel(
                        deletion_id=uuid4(),
                        message_id=model.id,
                        upload_id=model.attachment_upload_id,
                        actor_id=model.author_username,
                        scope_type=model.scope_type,
                        scope_id=model.scope_id,
                    )
                )
            await session.commit()
            await session.refresh(model)
            return _to_domain(model)

    async def list_by_scope(
        self,
        scope_type: str,
        scope_id: UUID,
        *,
        before: int | None = None,
        after: int | None = None,
        limit: int,
        include_deleted: bool = False,
    ) -> list[Message]:
        statement = select(MessageModel).where(
            MessageModel.scope_type == scope_type,
            MessageModel.scope_id == scope_id,
        )
        if not include_deleted:
            statement = statement.where(MessageModel.deleted_at.is_(None))

        if before is not None:
            # Hacia atrás se pide el tramo más nuevo y se invierte para devolver ascendente.
            statement = (
                statement.where(MessageModel.seq < before)
                .order_by(MessageModel.seq.desc())
                .limit(limit)
            )
            rows = await self._scalars(statement)
            return await self._with_mentions(list(reversed(rows)))

        if after is not None:
            statement = statement.where(MessageModel.seq > after)

        statement = statement.order_by(
            MessageModel.seq.asc() if after is not None else MessageModel.seq.desc()
        ).limit(limit)
        rows = await self._scalars(statement)
        if after is None:
            rows = list(reversed(rows))
        return await self._with_mentions(rows)

    async def list_changes_by_scope(
        self,
        scope_type: str,
        scope_id: UUID,
        *,
        after_seq: int,
        after_change_seq: int,
        limit: int,
        include_deleted: bool = True,
    ) -> list[Message]:
        statement = select(MessageModel).where(
            MessageModel.scope_type == scope_type,
            MessageModel.scope_id == scope_id,
            or_(
                MessageModel.seq > after_seq,
                MessageModel.change_seq > after_change_seq,
            ),
        )
        if not include_deleted:
            statement = statement.where(MessageModel.deleted_at.is_(None))
        statement = statement.order_by(MessageModel.change_seq.asc()).limit(limit)
        rows = await self._scalars(statement)
        return await self._with_mentions(rows)

    async def search_by_scope_ids(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        query: str | None = None,
        author: str | None = None,
        limit: int,
        offset: int = 0,
    ) -> list[Message]:
        if not scope_ids:
            return []
        statement = select(MessageModel).where(
            MessageModel.scope_type == scope_type,
            MessageModel.scope_id.in_(scope_ids),
            MessageModel.deleted_at.is_(None),
        )
        if query:
            statement = statement.where(MessageModel.content.icontains(query, autoescape=True))
        if author:
            statement = statement.where(MessageModel.author_username == author)
        statement = statement.order_by(MessageModel.seq.desc()).limit(limit).offset(offset)
        rows = await self._scalars(statement)
        return await self._with_mentions(rows)

    async def count_by_scope_ids(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        query: str | None = None,
        author: str | None = None,
    ) -> int:
        if not scope_ids:
            return 0
        statement = (
            select(func.count())
            .select_from(MessageModel)
            .where(
                MessageModel.scope_type == scope_type,
                MessageModel.scope_id.in_(scope_ids),
                MessageModel.deleted_at.is_(None),
            )
        )
        if query:
            statement = statement.where(MessageModel.content.icontains(query, autoescape=True))
        if author:
            statement = statement.where(MessageModel.author_username == author)
        async with self._sessions() as session:
            return int(await session.scalar(statement) or 0)

    async def investigation_activity(
        self,
        *,
        username: str | None,
        channel_ids: Collection[UUID],
        limit: int,
    ) -> tuple[int, list[Message]]:
        filters = [
            MessageModel.scope_type == "channel",
            MessageModel.deleted_at.is_(None),
        ]
        if username is not None:
            filters.append(MessageModel.author_username == username)
        if channel_ids:
            filters.append(MessageModel.scope_id.in_(channel_ids))

        count_statement = select(func.count()).select_from(MessageModel).where(*filters)
        items_statement = (
            select(MessageModel).where(*filters).order_by(MessageModel.seq.desc()).limit(limit)
        )
        async with self._sessions() as session:
            total = int(await session.scalar(count_statement) or 0)
            rows = (await session.scalars(items_statement)).all()
        return total, [_to_domain(row) for row in rows]

    async def latest_by_scope(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
    ) -> dict[UUID, Message]:
        if not scope_ids:
            return {}
        statement = (
            select(MessageModel)
            .where(
                MessageModel.scope_type == scope_type,
                MessageModel.scope_id.in_(scope_ids),
                MessageModel.deleted_at.is_(None),
            )
            .ext(distinct_on(MessageModel.scope_id))
            .order_by(MessageModel.scope_id, MessageModel.seq.desc())
        )
        async with self._sessions() as session:
            models = list((await session.scalars(statement)).all())
        messages = await self._with_mentions(models)
        return {message.scope_id: message for message in messages}

    async def unread_counts_by_scope(
        self,
        scope_type: str,
        username: str,
        scope_ids: Collection[UUID],
        read_positions: Mapping[UUID, int],
    ) -> dict[UUID, int]:
        if not scope_ids:
            return {}
        read_seq = (
            case(read_positions, value=MessageModel.scope_id, else_=0)
            if read_positions
            else literal(0)
        )
        statement = (
            select(MessageModel.scope_id, func.count())
            .where(
                MessageModel.scope_type == scope_type,
                MessageModel.scope_id.in_(scope_ids),
                MessageModel.author_username != username,
                MessageModel.deleted_at.is_(None),
                MessageModel.seq > read_seq,
            )
            .group_by(MessageModel.scope_id)
        )
        async with self._sessions() as session:
            rows = (await session.execute(statement)).all()
        return {scope_id: int(count) for scope_id, count in rows}

    async def last_seq_by_scope(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        exclude_author: str | None = None,
    ) -> dict[UUID, int]:
        if not scope_ids:
            return {}
        statement = (
            select(MessageModel.scope_id, func.max(MessageModel.seq))
            .where(
                MessageModel.scope_type == scope_type,
                MessageModel.scope_id.in_(scope_ids),
                MessageModel.deleted_at.is_(None),
            )
            .group_by(MessageModel.scope_id)
        )
        if exclude_author is not None:
            statement = statement.where(MessageModel.author_username != exclude_author)
        async with self._sessions() as session:
            rows = (await session.execute(statement)).all()
        return {scope_id: seq for scope_id, seq in rows if seq is not None}

    async def _scalars(self, statement: Select[tuple[MessageModel]]) -> list[MessageModel]:
        async with self._sessions() as session:
            return list((await session.scalars(statement)).all())

    async def _with_mentions(self, models: list[MessageModel]) -> list[Message]:
        if not models:
            return []
        async with self._sessions() as session:
            mentions = await _load_mentions(session, [model.id for model in models])
            reactions = await self._list_reactions(session, [model.id for model in models])
        return [
            replace(
                _to_domain(model),
                mentions=mentions.get(model.id, ()),
                reactions=reactions.get(model.id, ()),
            )
            for model in models
        ]

    async def unread_mention_counts(
        self,
        username: str,
        read_positions: Mapping[UUID, int],
    ) -> dict[UUID, int]:
        if not read_positions:
            return {}
        read_seq = case(read_positions, value=MessageModel.scope_id, else_=0)
        statement = (
            select(MessageModel.scope_id, func.count())
            .join(
                MessageMentionRecipientModel,
                MessageModel.id == MessageMentionRecipientModel.message_id,
            )
            .where(
                MessageMentionRecipientModel.username == username,
                MessageModel.scope_type == SCOPE_CHANNEL,
                MessageModel.scope_id.in_(read_positions.keys()),
                MessageModel.deleted_at.is_(None),
                MessageMentionRecipientModel.seq > read_seq,
            )
            .group_by(MessageModel.scope_id)
        )
        async with self._sessions() as session:
            rows = (await session.execute(statement)).all()
        return {scope_id: int(count) for scope_id, count in rows}

    async def mark_scope_deleted_and_purge(self, scope_type: str, scope_id: UUID) -> int:
        """Marca la guarda como eliminada y purga los mensajes en una sola transacción.

        El UPSERT bloquea a los envíos que estén leyendo la guarda. Si un envío ya insertó,
        esta transacción lo espera y después lo borra. Si la guarda todavía no existía, la
        crea para que cualquier envío posterior la encuentre marcada.
        """
        guard = ScopeGuardModel
        async with self._sessions.begin() as session:
            await session.execute(
                insert(guard)
                .values(
                    scope_type=scope_type,
                    scope_id=scope_id,
                    deleted_at=func.now(),
                )
                .on_conflict_do_update(
                    index_elements=[guard.scope_type, guard.scope_id],
                    set_={"deleted_at": func.now()},
                )
            )
            result = await session.execute(
                delete(MessageModel).where(
                    MessageModel.scope_type == scope_type,
                    MessageModel.scope_id == scope_id,
                )
            )
            return int(result.rowcount or 0)

    async def toggle_reaction(
        self,
        message_id: UUID,
        *,
        username: str,
        emoji: str,
    ) -> MessageReaction:
        async with self._sessions() as session:
            inserted = await session.scalar(
                insert(MessageReactionModel)
                .values(message_id=message_id, username=username, emoji=emoji)
                .on_conflict_do_nothing(
                    index_elements=[
                        MessageReactionModel.message_id,
                        MessageReactionModel.username,
                        MessageReactionModel.emoji,
                    ]
                )
                .returning(MessageReactionModel.message_id)
            )
            if inserted is None:
                await session.execute(
                    delete(MessageReactionModel).where(
                        MessageReactionModel.message_id == message_id,
                        MessageReactionModel.username == username,
                        MessageReactionModel.emoji == emoji,
                    )
                )
            await session.flush()
            usernames = tuple(
                await session.scalars(
                    select(MessageReactionModel.username)
                    .where(
                        MessageReactionModel.message_id == message_id,
                        MessageReactionModel.emoji == emoji,
                    )
                    .order_by(
                        MessageReactionModel.created_at,
                        MessageReactionModel.username,
                    )
                )
            )
            await session.commit()
            return MessageReaction(emoji=emoji, usernames=usernames)

    @staticmethod
    async def _list_reactions(
        session: AsyncSession,
        message_ids: list[UUID],
    ) -> dict[UUID, tuple[MessageReaction, ...]]:
        if not message_ids:
            return {}
        rows = (
            await session.execute(
                select(
                    MessageReactionModel.message_id,
                    MessageReactionModel.emoji,
                    MessageReactionModel.username,
                )
                .where(MessageReactionModel.message_id.in_(message_ids))
                .order_by(
                    MessageReactionModel.message_id,
                    MessageReactionModel.emoji,
                    MessageReactionModel.created_at,
                    MessageReactionModel.username,
                )
            )
        ).all()
        grouped: dict[UUID, dict[str, list[str]]] = {}
        for message_id, emoji, username in rows:
            grouped.setdefault(message_id, {}).setdefault(emoji, []).append(username)
        return {
            message_id: tuple(
                MessageReaction(emoji=emoji, usernames=tuple(usernames))
                for emoji, usernames in by_emoji.items()
            )
            for message_id, by_emoji in grouped.items()
        }
