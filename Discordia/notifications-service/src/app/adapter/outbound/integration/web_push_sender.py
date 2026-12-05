import json
from datetime import UTC, datetime
from types import SimpleNamespace

from aiohttp import ClientError, ClientSession, TraceConfig, TraceRequestRedirectParams
from py_vapid import Vapid
from pywebpush import WebPushException, webpush_async

from app.adapter.outbound.integration.chat_push_payload import (
    push_log_identity,
    push_notification_body,
    push_notification_data,
)
from app.adapter.web_push_endpoint import allowed_web_push_host, is_wns_host
from app.application.model.chat_push import PushRecipient
from app.application.model.incoming_call_push import IncomingCallPush
from app.application.port.outbound.chat_push import PushNotification, UnregisteredPushToken
from app.core.logging import get_logger

log = get_logger(__name__)


async def _reject_redirect(
    _session: ClientSession, _context: SimpleNamespace, _params: TraceRequestRedirectParams
) -> None:
    raise ClientError("Web Push redirects are disabled")


class WebPushError(Exception):
    pass


class WebPushSender:
    def __init__(
        self,
        private_key: str,
        subject: str,
        *,
        timeout_seconds: float = 5,
    ) -> None:
        key = private_key.strip()
        try:
            self._private_key = (
                Vapid.from_pem(key.encode())
                if key.startswith("-----BEGIN ")
                else Vapid.from_string(key)
            )
        except (TypeError, ValueError):
            raise ValueError(
                "WEB_PUSH_VAPID_PRIVATE_KEY must be a valid VAPID private key"
            ) from None
        self._subject = subject
        self._timeout_seconds = timeout_seconds

    async def send(
        self,
        token: str,
        notification: PushNotification,
        *,
        recipient: PushRecipient | None = None,
    ) -> None:
        ttl = 300
        request_timeout = self._timeout_seconds
        if isinstance(notification, IncomingCallPush):
            ttl = int((notification.expires_at - datetime.now(UTC)).total_seconds())
            if ttl <= 0:
                return
            request_timeout = min(request_timeout, ttl)
        subscription, host = self._subscription(token)
        headers = (
            {"X-WNS-Type": "wns/raw", "Content-Type": "application/octet-stream"}
            if is_wns_host(host)
            else None
        )
        if headers is not None and isinstance(notification, IncomingCallPush):
            headers["X-WNS-TTL"] = str(ttl)
        payload = json.dumps(
            {
                "title": "Discordia",
                "body": push_notification_body(notification),
                "data": push_notification_data(notification, recipient),
            },
            separators=(",", ":"),
        )
        try:
            # The provider URL and VAPID audience belong to the stored subscription.
            trace = TraceConfig()
            trace.on_request_redirect.append(_reject_redirect)
            async with ClientSession(trace_configs=[trace]) as session:
                await webpush_async(
                    subscription,
                    data=payload,
                    vapid_private_key=self._private_key,
                    vapid_claims={"sub": self._subject},
                    timeout=request_timeout,
                    ttl=ttl,
                    headers=headers,
                    aiohttp_session=session,
                )
        except (WebPushException, ClientError, TimeoutError) as error:
            status = (
                getattr(error.response, "status", None)
                if isinstance(error, WebPushException)
                else None
            )
            if status in {404, 410}:
                raise UnregisteredPushToken from None
            reason = "provider_rejected" if status is not None else "transport_failure"
            log.warning(
                "push.web.failed",
                reason=reason,
                provider_status=status,
                **push_log_identity(notification),
            )
            raise WebPushError(reason) from None
        log.info("push.web.accepted", outcome="accepted", **push_log_identity(notification))

    @staticmethod
    def _subscription(token: str) -> tuple[dict[str, str | dict[str, str]], str]:
        try:
            value = json.loads(token)
        except json.JSONDecodeError:
            raise UnregisteredPushToken from None
        if not isinstance(value, dict):
            raise UnregisteredPushToken from None
        endpoint = value.get("endpoint")
        host = allowed_web_push_host(endpoint) if isinstance(endpoint, str) else None
        if host is None:
            raise UnregisteredPushToken
        return value, host
