import json
from datetime import UTC, datetime
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest
from httpx import ASGITransport, AsyncClient

from app.adapter.inbound.web.push_installations import push_installation_api
from app.application.port.outbound.push_installation_repository import (
    InstallationConflict,
    InstallationLease,
    InstallationNotFound,
    InstallationStoreUnavailable,
)
from app.core.logging import configure_logging

PUSH_TOKEN = "ExpoPushToken[synthetic-token]"
SESSION_ID = uuid4()
INSTALLATION_ID = uuid4()
VERSION = uuid4()
PATH = f"/api/v1/notifications/installations/{INSTALLATION_ID}"


def principal(**claims: object) -> dict[str, str]:
    return {
        "X-Discordia-Username": str(claims.get("sub", "test-user")),
        "X-Discordia-Session-Id": str(claims.get("sid", SESSION_ID)),
    }


@pytest.fixture
def dependencies():
    configure_logging("INFO")
    service = AsyncMock()
    service.register.return_value = VERSION
    service.unregister.return_value = VERSION
    application = push_installation_api(lambda: service)
    return application, service


async def test_register_and_delete_pass_authenticated_identity_and_version(dependencies) -> None:
    app, service = dependencies
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        result = await client.put(
            PATH, json={"platform": "android", "token": PUSH_TOKEN}, headers=principal()
        )
        assert result.status_code == 204
        assert result.headers["etag"] == f'"{VERSION}"'
        assert not result.content
        assert service.register.await_args.kwargs == {"provider": "expo"}
        assert service.register.await_args.args == (
            INSTALLATION_ID,
            "test-user",
            SESSION_ID,
            "android",
            PUSH_TOKEN,
            None,
        )

        result = await client.delete(PATH, headers={**principal(), "If-Match": f'"{VERSION}"'})
        assert result.status_code == 204
        assert result.headers["etag"] == f'"{VERSION}"'
        service.unregister.assert_awaited_once_with(
            INSTALLATION_ID, "test-user", SESSION_ID, VERSION
        )


@pytest.mark.parametrize("headers", [{}, principal(sub="INVALID"), principal(sid="invalid")])
async def test_invalid_identity_never_reaches_registry(dependencies, headers) -> None:
    app, service = dependencies
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        result = await client.put(
            PATH, json={"platform": "android", "token": PUSH_TOKEN}, headers=headers
        )
    assert result.status_code == 401
    service.register.assert_not_awaited()


async def test_invalid_input_does_not_echo_token_and_version_is_required_for_delete(
    dependencies,
) -> None:
    app, service = dependencies
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        result = await client.put(
            PATH,
            json={"platform": "android", "token": "invalid-sensitive-value", "username": "other"},
            headers=principal(),
        )
        assert result.status_code == 422
        assert "invalid-sensitive-value" not in result.text
        assert (await client.delete(PATH, headers=principal())).status_code == 428
    service.register.assert_not_awaited()
    service.unregister.assert_not_awaited()


async def test_stale_write_returns_precondition_failed(dependencies) -> None:
    app, service = dependencies
    service.register.side_effect = InstallationConflict
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        result = await client.put(
            PATH,
            json={"platform": "ios", "token": PUSH_TOKEN},
            headers={**principal(), "If-Match": f'"{VERSION}"'},
        )
    assert result.status_code == 412


async def test_registry_logs_correlation_and_safe_failure_reason(dependencies, caplog) -> None:
    app, service = dependencies
    service.register.side_effect = InstallationStoreUnavailable("private database URL or token")
    request_id = str(uuid4())
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        response = await client.put(
            PATH,
            json={"platform": "android", "token": PUSH_TOKEN},
            headers={**principal(), "X-Request-Id": request_id},
        )

    assert response.status_code == 503
    assert response.headers["x-request-id"] == request_id
    entry = next(
        json.loads(record.getMessage())
        for record in caplog.records
        if "push.installation.http.completed" in record.getMessage()
    )
    assert entry["request_id"] == request_id
    assert entry["event"]["reason"] == "INSTALLATION_STORE_UNAVAILABLE"
    assert entry["http"]["response"]["status_code"] == 503
    assert entry["error"]["type"] == "InstallationStoreUnavailable"
    assert PUSH_TOKEN not in caplog.text
    assert "private database URL or token" not in caplog.text


async def test_legacy_fcm_registration_is_rejected(dependencies):
    app, service = dependencies
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        response = await client.put(
            PATH,
            json={"platform": "android", "provider": "fcm", "token": "native:registration-token"},
            headers=principal(),
        )
    assert response.status_code == 422
    assert "native:registration-token" not in response.text
    service.register.assert_not_awaited()


@pytest.mark.parametrize(
    "endpoint",
    [
        "https://fcm.googleapis.com/wp/subscriptions/123",
        "https://push.services.mozilla.com/wpush/v2/synthetic",
        "https://updates.push.services.mozilla.com/wpush/v2/synthetic",
        "https://web.push.apple.com/synthetic",
        "https://wns2-test1.notify.windows.com/w/?token=synthetic%2Fone",
        "https://wns2-test2p.notify.windows.com:443/w/?token=synthetic%2Ftwo",
    ],
)
async def test_web_push_subscription_is_canonicalized(dependencies, endpoint):
    app, service = dependencies
    subscription = {
        "keys": {"p256dh": "browser-public-key", "auth": "browser-auth-secret"},
        "endpoint": endpoint,
    }
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        response = await client.put(
            PATH,
            json={"platform": "web", "provider": "webpush", "token": json.dumps(subscription)},
            headers=principal(),
        )
    assert response.status_code == 204
    assert service.register.await_args.kwargs == {"provider": "webpush"}
    assert service.register.await_args.args[3] == "web"
    assert service.register.await_args.args[4] == (
        f'{{"endpoint":"{endpoint}",'
        '"keys":{"auth":"browser-auth-secret","p256dh":"browser-public-key"}}'
    )


@pytest.mark.parametrize(
    "endpoint",
    [
        "https://wns2-test.notify.windows.com.example.test/w/",
        "https://other.notify.windows.com/w/",
        "https://wns2-test.sub.notify.windows.com/w/",
        "https://wns2-.notify.windows.com/w/",
        "https://unrelated.example.test/w/",
        "https://[invalid",
        "http://wns2-test.notify.windows.com/w/",
        "https://synthetic-user:synthetic-secret@wns2-test.notify.windows.com/w/",
        "https://wns2-test.notify.windows.com:8443/w/",
        "https://wns2-test.notify.windows.com:invalid/w/",
        "https://wns2-test.notify.windows.com:/w/",
        "https://wns2-test.notify.windows.com\n/w/",
        "https://synthetic-user@fcm.googleapis.com/w/",
        "https://fcm.googleapis.com:8443/w/",
    ],
)
async def test_web_push_rejects_unsupported_endpoint_without_echoing_subscription(
    dependencies, endpoint, caplog
):
    app, service = dependencies
    token = json.dumps(
        {"endpoint": endpoint, "keys": {"p256dh": "browser-key", "auth": "browser-auth-secret"}}
    )
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        response = await client.put(
            PATH,
            json={"platform": "web", "provider": "webpush", "token": token},
            headers=principal(),
        )
    assert response.status_code == 422
    assert endpoint not in response.text
    assert "browser-auth-secret" not in response.text
    assert endpoint not in caplog.text
    assert "browser-auth-secret" not in caplog.text
    service.register.assert_not_awaited()


async def test_owner_can_read_lease_and_pause_with_version(dependencies) -> None:
    app, service = dependencies
    expires_at = datetime(2026, 12, 10, tzinfo=UTC)
    service.get_lease.return_value = InstallationLease(VERSION, expires_at, False, True)
    service.set_paused.return_value = VERSION
    async with AsyncClient(transport=ASGITransport(app=app), base_url="http://ns") as client:
        result = await client.get(PATH, headers=principal())
        assert result.status_code == 200
        assert result.json() == {
            "expiresAt": "2026-12-10T00:00:00Z",
            "paused": False,
            "active": True,
        }
        assert result.headers["etag"] == f'"{VERSION}"'
        service.get_lease.assert_awaited_once_with(INSTALLATION_ID, "test-user", SESSION_ID)
        assert (
            await client.patch(PATH, json={"paused": True}, headers=principal())
        ).status_code == 428
        result = await client.patch(
            PATH, json={"paused": True}, headers={**principal(), "If-Match": f'"{VERSION}"'}
        )
        assert result.status_code == 204
        service.set_paused.assert_awaited_once_with(
            INSTALLATION_ID, "test-user", SESSION_ID, VERSION, True
        )
        service.set_paused.side_effect = InstallationConflict
        result = await client.patch(
            PATH, json={"paused": False}, headers={**principal(), "If-Match": f'"{VERSION}"'}
        )
        assert result.status_code == 412
        service.get_lease.side_effect = InstallationNotFound
        assert (await client.get(PATH, headers=principal())).status_code == 404
