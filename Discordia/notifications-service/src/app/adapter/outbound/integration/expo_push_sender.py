from asyncio import Semaphore, timeout
from collections.abc import Sequence
from datetime import UTC, datetime
from typing import Never

import httpx

from app.adapter.outbound.integration.chat_push_payload import (
    push_log_identity,
    push_notification_body,
    push_notification_data,
    push_notification_group,
)
from app.application.model.chat_push import PushRecipient
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import PushNotification, UnregisteredPushToken
from app.application.port.outbound.expo_receipts import ExpoReceiptLookupError, ExpoReceiptOutcome
from app.core.logging import get_logger

log = get_logger(__name__)
_SEND_URL = "https://exp.host/--/api/v2/push/send"
_RECEIPTS_URL = "https://exp.host/--/api/v2/push/getReceipts"
_MAX_RECEIPTS = 1000
_ERROR_CODES = {
    "DeviceNotRegistered": "device_not_registered",
    "MessageRateExceeded": "rate_limited",
    "MessageTooBig": "message_too_big",
    "InvalidCredentials": "invalid_credentials",
    "MismatchSenderId": "invalid_credentials",
    "UNAUTHORIZED": "unauthorized",
}


class ExpoPushError(Exception):
    def __init__(self, code: str) -> None:
        self.code = code
        super().__init__(code)


class ExpoPushSender:
    def __init__(
        self,
        client: httpx.AsyncClient,
        *,
        access_token: str | None = None,
        timeout_seconds: float = 5,
        concurrency: int = 4,
    ) -> None:
        self._client = client
        self._headers = {"Authorization": f"Bearer {access_token}"} if access_token else {}
        self._timeout_seconds = timeout_seconds
        self._slots = Semaphore(concurrency)

    async def send(
        self,
        token: str,
        notification: PushNotification,
        *,
        recipient: PushRecipient | None = None,
    ) -> str | None:
        title = f"{recipient.alias or recipient.username} · Discordia" if recipient else "Discordia"
        payload: dict[str, object] = {
            "to": token,
            "title": title,
            "body": push_notification_body(notification),
            "sound": "default",
            "collapseId": push_notification_group(notification),
            "data": push_notification_data(notification, recipient),
        }
        deadline_timeout = self._timeout_seconds
        if isinstance(notification, IncomingCallPush):
            expiration = int(notification.expires_at.timestamp())
            remaining = expiration - datetime.now(UTC).timestamp()
            if remaining <= 0:
                return None
            deadline_timeout = min(deadline_timeout, remaining)
            payload.update(expiration=expiration, priority="high", categoryId="incoming_call")
        try:
            data = await self._post(_SEND_URL, payload, timeout_seconds=deadline_timeout)
            ticket = self._ticket_id(data)
        except ExpoPushError as error:
            self._fail(notification, error.code)
        log.info(
            "push.expo.accepted",
            ticket_id=ticket,
            outcome="accepted",
            **push_log_identity(notification),
        )
        return ticket

    async def get_receipts(self, ticket_ids: Sequence[str]) -> dict[str, ExpoReceiptOutcome]:
        """Return the classified receipts that Expo has made available."""
        if not ticket_ids:
            return {}
        if len(ticket_ids) > _MAX_RECEIPTS:
            raise ValueError("Expo receipt batch exceeds the provider limit")
        try:
            data = await self._post(_RECEIPTS_URL, {"ids": list(ticket_ids)})
        except ExpoPushError as error:
            raise ExpoReceiptLookupError(
                error.code, retryable=error.code != "http_rejected"
            ) from None
        if not isinstance(data, dict):
            raise ExpoReceiptLookupError("invalid_response", retryable=True)

        outcomes: dict[str, ExpoReceiptOutcome] = {}
        for ticket_id in ticket_ids:
            receipt = data.get(ticket_id)
            if not isinstance(receipt, dict):
                continue
            if receipt.get("status") == "ok":
                outcomes[ticket_id] = "accepted"
            elif receipt.get("status") == "error":
                details = receipt.get("details")
                code = details.get("error") if isinstance(details, dict) else None
                outcomes[ticket_id] = (
                    "device_not_registered" if code == "DeviceNotRegistered" else "failed"
                )
        return outcomes

    async def _post(
        self, url: str, payload: dict[str, object], *, timeout_seconds: float | None = None
    ) -> object:
        try:
            async with timeout(timeout_seconds or self._timeout_seconds), self._slots:
                response = await self._client.post(url, headers=self._headers, json=payload)
        except (TimeoutError, httpx.TimeoutException):
            raise ExpoPushError("timeout") from None
        except httpx.RequestError:
            raise ExpoPushError("transport_failure") from None
        if response.status_code == 429:
            raise ExpoPushError("rate_limited")
        if response.status_code >= 500:
            raise ExpoPushError("upstream_failure")
        if not response.is_success:
            raise ExpoPushError("http_rejected")
        try:
            body = response.json()
        except ValueError:
            raise ExpoPushError("invalid_response") from None
        return body.get("data") if isinstance(body, dict) else None

    @staticmethod
    def _fail(notification: PushNotification, code: str) -> Never:
        log.warning("push.expo.failed", reason=code, **push_log_identity(notification))
        if code == "device_not_registered":
            raise UnregisteredPushToken from None
        raise ExpoPushError(code) from None

    @staticmethod
    def _ticket_id(ticket: object) -> str:
        if not isinstance(ticket, dict):
            raise ExpoPushError("invalid_response")
        if ticket.get("status") == "error":
            details = ticket.get("details")
            code = details.get("error") if isinstance(details, dict) else None
            reason = (
                _ERROR_CODES.get(code, "ticket_rejected")
                if isinstance(code, str)
                else "ticket_rejected"
            )
            raise ExpoPushError(reason)
        ticket_id = ticket.get("id")
        if ticket.get("status") != "ok" or not isinstance(ticket_id, str) or not ticket_id:
            raise ExpoPushError("invalid_response")
        if (
            len(ticket_id) > 128
            or not ticket_id.isascii()
            or not all(character.isalnum() or character in "-_" for character in ticket_id)
        ):
            raise ExpoPushError("invalid_response")
        return ticket_id
