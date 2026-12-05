"""Serialización compartida de mensajes y frames del protocolo WebSocket."""

from datetime import UTC, datetime
from uuid import UUID

from app.application.model.message import (
    SCOPE_DM,
    Message,
    MessagePage,
    MessageSearchPage,
    ReactionUpdate,
)
from app.application.model.read_state import ChannelReadState


def isoformat_utc(value: datetime) -> str:
    return value.astimezone(UTC).isoformat(timespec="milliseconds").replace("+00:00", "Z")


def _attachment_payload(message: Message) -> dict[str, str] | None:
    if message.attachment_upload_id is None or message.is_deleted:
        return None
    payload = {
        "uploadId": str(message.attachment_upload_id),
        "status": "confirmed" if message.attachment_confirmed else "pending",
    }
    if message.attachment_filename is not None:
        payload["filename"] = message.attachment_filename
    return payload


def message_payload(message: Message) -> dict[str, object]:
    payload: dict[str, object] = {
        "id": str(message.id),
        "seq": message.seq,
        "changeSeq": message.change_seq,
        "author": message.author_username,
        "content": message.content,
        "createdAt": isoformat_utc(message.created_at),
        "editedAt": isoformat_utc(message.edited_at) if message.edited_at else None,
        "mentions": [{"kind": token.kind, "target": token.target} for token in message.mentions],
        "reactions": [
            {"emoji": reaction.emoji, "usernames": list(reaction.usernames)}
            for reaction in message.reactions
        ],
    }
    if message.scope_type == SCOPE_DM:
        payload["conversationId"] = str(message.scope_id)
    else:
        payload["channelId"] = str(message.scope_id)
    if (attachment := _attachment_payload(message)) is not None:
        payload["attachment"] = attachment
    return payload


def history_page_payload(page: MessagePage) -> dict[str, object]:
    change_sequences = [
        message.change_seq for message in page.items if message.change_seq is not None
    ]
    return {
        "items": [message_payload(message) for message in page.items],
        "nextBefore": page.next_before,
        "nextAfter": page.next_after,
        "nextChangeSeq": max(change_sequences) if change_sequences else 0,
    }


def message_search_payload(page: MessageSearchPage) -> dict[str, object]:
    return {
        "items": [message_payload(message) for message in page.items],
        "total": page.total,
    }


def read_state_list_payload(states: list[ChannelReadState]) -> dict[str, object]:
    return {
        "items": [
            {
                "channelId": str(state.channel_id),
                "serverId": str(state.server_id),
                "lastSeq": state.last_seq,
                "lastReadSeq": state.last_read_seq,
                "hasUnread": state.has_unread,
                "hasMention": state.has_mention,
                "mentionCount": state.mention_count,
            }
            for state in states
        ]
    }


def ready_frame(username: str) -> dict[str, object]:
    return {"type": "ready", "username": username}


def subscribed_frame(channel_id: UUID, *, resynced: bool) -> dict[str, object]:
    return {
        "type": "subscribed",
        "channelId": str(channel_id),
        "resynced": resynced,
    }


def resync_required_frame(channel_id: UUID, reason: str) -> dict[str, object]:
    return {
        "type": "resync_required",
        "channelId": str(channel_id),
        "reason": reason,
    }


def message_created_frame(message: Message) -> dict[str, object]:
    return {"type": "message.created", "message": message_payload(message)}


def message_updated_frame(message: Message) -> dict[str, object]:
    return {"type": "message.updated", "message": message_payload(message)}


def reaction_updated_frame(reaction: ReactionUpdate) -> dict[str, object]:
    return {
        "type": "reaction.updated",
        "messageId": str(reaction.message_id),
        "channelId": str(reaction.channel_id),
        "messageSeq": reaction.message_seq,
        "emoji": reaction.emoji,
        "usernames": list(reaction.usernames),
    }


def mention_created_frame(message: Message, server_id: UUID) -> dict[str, object]:
    """Aviso dirigido al usuario mencionado, aunque no tenga el canal abierto."""
    return {
        "type": "mention.created",
        "message": message_payload(message),
        "channelId": str(message.scope_id),
        "serverId": str(server_id),
    }


def channel_activity_frame(message: Message, server_id: UUID) -> dict[str, object]:
    """Aviso liviano de un mensaje nuevo en un canal que la conexión ve pero no tiene abierto."""
    return {
        "type": "channel.activity",
        "channelId": str(message.scope_id),
        "serverId": str(server_id),
        "seq": message.seq,
    }


def deleted_tombstone_frame(
    *,
    message_id: UUID,
    channel_id: UUID,
    seq: int | None,
    change_seq: int | None = None,
    deleted_at: datetime | None,
) -> dict[str, object]:
    """Frame del borrado, reutilizado por el catch-up y por el evento en vivo."""
    return {
        "type": "message.deleted",
        "messageId": str(message_id),
        "channelId": str(channel_id),
        "seq": seq,
        "changeSeq": change_seq,
        "deletedAt": isoformat_utc(deleted_at) if deleted_at else None,
    }


def dm_deleted_tombstone_frame(
    *,
    message_id: UUID,
    conversation_id: UUID,
    seq: int | None,
    deleted_at: datetime | None,
) -> dict[str, object]:
    """Frame de borrado de un DM, reutilizado por el evento en vivo."""
    return {
        "type": "message.deleted",
        "messageId": str(message_id),
        "conversationId": str(conversation_id),
        "seq": seq,
        "deletedAt": isoformat_utc(deleted_at) if deleted_at else None,
    }


def message_deleted_frame(message: Message) -> dict[str, object]:
    """Tombstone del catch-up: el historial REST no lo devuelve, el delta sí."""
    return deleted_tombstone_frame(
        message_id=message.id,
        channel_id=message.scope_id,
        seq=message.seq,
        change_seq=message.change_seq,
        deleted_at=message.deleted_at,
    )


def ack_frame(
    nonce: UUID,
    message: Message,
    *,
    conversation_id: UUID | None = None,
) -> dict[str, object]:
    frame: dict[str, object] = {
        "type": "ack",
        "nonce": str(nonce),
        "messageId": str(message.id),
        "seq": message.seq,
    }
    if conversation_id is not None:
        frame["conversationId"] = str(conversation_id)
    if message.mentions:
        frame["mentions"] = [
            {"kind": token.kind, "target": token.target} for token in message.mentions
        ]
    if (attachment := _attachment_payload(message)) is not None:
        frame["attachment"] = attachment
    return frame


def pong_frame() -> dict[str, object]:
    return {"type": "pong"}


def error_frame(
    code: str, detail: str, nonce: UUID | None = None, *, request_id: UUID | None = None
) -> dict[str, object]:
    frame: dict[str, object] = {
        "type": "error",
        "code": code,
        "detail": detail,
        "nonce": None if nonce is None else str(nonce),
    }
    if request_id is not None:
        frame["requestId"] = str(request_id)
    return frame


def server_watch_ack_frame(server_id: UUID | None, request_id: UUID) -> dict[str, object]:
    return {
        "type": "server.watch.set.ack",
        "serverId": str(server_id) if server_id is not None else None,
        "requestId": str(request_id),
    }


def presence_statuses_frame(request_id: UUID, statuses: dict[str, str]) -> dict[str, object]:
    return {"type": "presence.statuses", "requestId": str(request_id), "statuses": statuses}
