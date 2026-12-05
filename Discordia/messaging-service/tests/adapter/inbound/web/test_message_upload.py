import json
from datetime import UTC, datetime, timedelta
from types import SimpleNamespace
from unittest.mock import AsyncMock
from uuid import uuid4

import httpx
import pytest

from app.adapter.inbound.web.websocket import _handle_frame
from app.adapter.outbound.integration.bis_message_upload import BisMessageUploadClient
from app.application.errors import (
    AttachmentUnavailableError,
    ChannelAccessDeniedError,
    DmBlockedError,
    InvalidMessageContentError,
    UploadReservationUnavailable,
)
from app.application.model.channel_access import ChannelAccess
from app.application.model.dm_conversation import conversation_id_for
from app.application.port.outbound.dm_policy import DmPolicyResult
from app.application.service.check_linked_message_upload import CheckLinkedMessageUploadService
from app.application.service.prepare_message_upload import PrepareMessageUploadService


async def test_channel_reservation_forwards_the_authenticated_actor_and_stable_key():
    request_id, upload_id, server_id, channel_id = (uuid4() for _ in range(4))
    filename = "informe.pdf"
    signed_url = "https://storage.googleapis.com/message-files/example?signature=fake"
    headers = {"x-goog-if-generation-match": "0", "x-goog-content-length-range": "1,30000000"}
    transport = AsyncMock(
        return_value=httpx.Response(
            200,
            json={
                "upload_id": str(upload_id),
                "method": "PUT",
                "url": signed_url,
                "headers": headers,
                "expires_at": "2026-12-01T12:00:00Z",
            },
        )
    )
    access = AsyncMock()
    attachments = AsyncMock()
    access.authorize.return_value = ChannelAccess(
        channel_id, server_id, "TEXT", frozenset({"view_channels", "send_messages"})
    )
    async with httpx.AsyncClient(transport=httpx.MockTransport(transport)) as client:
        prepare = PrepareMessageUploadService(
            access,
            AsyncMock(),
            BisMessageUploadClient(client, "https://bis.example", AsyncMock(get=_get_token)),
            attachments,
        )
        socket = AsyncMock()
        await _handle_frame(
            socket,
            "lucia",
            {
                "type": "attachment.prepare",
                "requestId": str(request_id),
                "channelId": str(channel_id),
                "filename": filename,
                "actor_id": "other",
            },
            SimpleNamespace(prepare_message_upload=prepare),
        )
    access.authorize.assert_awaited_once_with(channel_id, "lucia")
    attachments.record_prepared_attachment.assert_awaited_once_with(
        upload_id,
        "lucia",
        "channel",
        channel_id,
        filename=filename,
        link_before=datetime(2026, 12, 2, 12, tzinfo=UTC),
    )
    request = transport.await_args.args[0]
    assert request.headers["Idempotency-Key"] == str(request_id)
    assert request.headers["Authorization"] == "Bearer test-token"
    assert json.loads(request.content) == {
        "actor_id": "lucia",
        "destination": {
            "type": "CHANNEL",
            "server_id": str(server_id),
            "channel_id": str(channel_id),
        },
        "filename": filename,
    }
    frame = socket.send_json.await_args.args[0]
    assert (frame["type"], frame["requestId"], frame["uploadId"], frame["url"]) == (
        "attachment.prepared",
        str(request_id),
        str(upload_id),
        signed_url,
    )


async def _get_token() -> str:
    return "test-token"


async def test_dm_preparation_reuses_request_identity_and_records_the_conversation():
    request_id, upload_id = uuid4(), uuid4()
    dm_policy = AsyncMock()
    dm_policy.check.return_value = DmPolicyResult(True, False)
    reservations, attachments = AsyncMock(), AsyncMock()
    expires_at = datetime(2026, 12, 1, 12, tzinfo=UTC)
    reservations.reserve.return_value = SimpleNamespace(upload_id=upload_id, expires_at=expires_at)
    service = PrepareMessageUploadService(AsyncMock(), dm_policy, reservations, attachments)

    await service.for_dm("lucia", request_id, " MATEO ", " informe.pdf ")
    await service.for_dm("lucia", request_id, "mateo", "informe.pdf")

    assert reservations.reserve.await_count == 2
    assert reservations.reserve.await_args_list[0] == reservations.reserve.await_args_list[1]
    attachments.record_prepared_attachment.assert_awaited_with(
        upload_id,
        "lucia",
        "dm",
        conversation_id_for("lucia", "mateo"),
        filename="informe.pdf",
        link_before=expires_at + timedelta(hours=24),
    )


async def test_dm_preparation_rejects_a_blocked_contact() -> None:
    dm_policy, reservations, attachments = AsyncMock(), AsyncMock(), AsyncMock()
    dm_policy.check.return_value = DmPolicyResult(True, True)
    service = PrepareMessageUploadService(AsyncMock(), dm_policy, reservations, attachments)

    with pytest.raises(DmBlockedError):
        await service.for_dm("lucia", uuid4(), "mateo", "informe.pdf")

    reservations.reserve.assert_not_awaited()
    attachments.record_prepared_attachment.assert_not_awaited()


@pytest.mark.parametrize("filename", ["../informe.pdf", "carpeta\\informe.pdf", "a\nb.pdf", ".."])
async def test_invalid_attachment_display_name_does_not_reserve_in_fs(filename: str) -> None:
    dm_policy, reservations, attachments = AsyncMock(), AsyncMock(), AsyncMock()
    dm_policy.check.return_value = DmPolicyResult(True, False)
    service = PrepareMessageUploadService(AsyncMock(), dm_policy, reservations, attachments)
    with pytest.raises(InvalidMessageContentError):
        await service.for_dm("lucia", uuid4(), "mateo", filename)
    reservations.reserve.assert_not_awaited()
    attachments.record_prepared_attachment.assert_not_awaited()


async def test_revoked_permission_and_bis_timeout_leave_no_prepared_attachment():
    request_id, channel_id, server_id = (uuid4() for _ in range(3))
    access, attachments = AsyncMock(), AsyncMock()
    access.authorize.side_effect = [
        ChannelAccess(channel_id, server_id, "TEXT", frozenset({"view_channels"})),
        ChannelAccess(channel_id, server_id, "TEXT", frozenset({"view_channels", "send_messages"})),
    ]

    async def timeout(request: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("Simulated timeout", request=request)

    async with httpx.AsyncClient(transport=httpx.MockTransport(timeout)) as client:
        service = PrepareMessageUploadService(
            access,
            AsyncMock(),
            BisMessageUploadClient(client, "https://bis.example", AsyncMock(get=_get_token)),
            attachments,
        )
        with pytest.raises(ChannelAccessDeniedError):
            await service.for_channel("lucia", request_id, channel_id, "informe.pdf")
        with pytest.raises(UploadReservationUnavailable):
            await service.for_channel("lucia", request_id, channel_id, "informe.pdf")
    attachments.record_prepared_attachment.assert_not_awaited()


@pytest.mark.parametrize("status", ["PENDING", "CONFIRMED", "CLOSED"])
async def test_check_after_ambiguous_put_uses_the_authenticated_actor(status: str) -> None:
    request_id, upload_id = uuid4(), uuid4()
    transport = AsyncMock(return_value=httpx.Response(200, json={"status": status}))
    async with httpx.AsyncClient(transport=httpx.MockTransport(transport)) as client:
        service = PrepareMessageUploadService(
            AsyncMock(),
            AsyncMock(),
            BisMessageUploadClient(client, "https://bis.example", AsyncMock(get=_get_token)),
            AsyncMock(),
        )
        socket = AsyncMock()
        await _handle_frame(
            socket,
            "lucia",
            {
                "type": "attachment.check",
                "requestId": str(request_id),
                "uploadId": str(upload_id),
                "actor_id": "other",
            },
            SimpleNamespace(prepare_message_upload=service),
        )
    request = transport.await_args.args[0]
    assert request.method == "GET"
    assert request.url.path == f"/internal/v1/message-uploads/{upload_id}"
    assert request.headers["X-Upload-Actor"] == "lucia"
    socket.send_json.assert_awaited_once_with(
        {
            "type": "attachment.status",
            "requestId": str(request_id),
            "uploadId": str(upload_id),
            "status": status.lower(),
        }
    )


async def test_linked_status_checks_read_access_before_querying_bis():
    message_id, upload_id, channel_id, server_id = (uuid4() for _ in range(4))
    messages, channels, uploads = AsyncMock(), AsyncMock(), AsyncMock()
    messages.find_by_id.return_value = SimpleNamespace(
        attachment_upload_id=upload_id,
        is_deleted=False,
        scope_id=channel_id,
        scope_type="channel",
        author_username="lucia",
    )
    channels.authorize.side_effect = [
        ChannelAccess(channel_id, server_id, "TEXT", frozenset()),
        ChannelAccess(channel_id, server_id, "TEXT", frozenset({"view_channels"})),
    ]
    uploads.status.return_value = "CONFIRMED"
    service = CheckLinkedMessageUploadService(messages, channels, AsyncMock(), uploads)

    with pytest.raises(AttachmentUnavailableError):
        await service.execute("mateo", message_id, upload_id)
    uploads.status.assert_not_awaited()
    assert await service.execute("mateo", message_id, upload_id) == "CONFIRMED"
    uploads.status.assert_awaited_once_with("lucia", upload_id)
