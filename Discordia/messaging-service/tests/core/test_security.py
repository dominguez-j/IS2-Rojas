from datetime import UTC, datetime
from uuid import UUID

import pytest

from app.core.security import AccessTokenVerifier, InvalidTokenError
from tests.support import TEST_JWT_ISSUER, TEST_JWT_SECRET, access_token


def _verifier() -> AccessTokenVerifier:
    return AccessTokenVerifier(TEST_JWT_SECRET, TEST_JWT_ISSUER)


def test_valid_token_returns_canonical_username_and_expiry() -> None:
    verified = _verifier().verify(access_token(" Lucia "))

    assert verified.username == "lucia"
    assert verified.expires_at > datetime.now(UTC)
    assert isinstance(verified.session_id, UUID)


def test_token_exposes_normalized_platform_roles() -> None:
    verified = _verifier().verify(access_token(roles=["staff"]))

    assert verified.roles == ("STAFF",)


def test_expired_token_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify(access_token(expires_in=-5))


def test_token_with_another_issuer_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify(access_token(issuer="https://attacker.example"))


def test_token_with_an_invalid_subject_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify(access_token("ab"))


def test_garbage_token_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify("not-a-token")


def test_verifier_requires_a_long_enough_secret() -> None:
    with pytest.raises(ValueError):
        AccessTokenVerifier("short", TEST_JWT_ISSUER)


class _Revocations:
    def __init__(self, revoked: bool) -> None:
        self.revoked = revoked

    async def is_revoked(self, _session_id: UUID) -> bool:
        return self.revoked


@pytest.mark.asyncio
async def test_revoked_session_is_rejected() -> None:
    verifier = AccessTokenVerifier(TEST_JWT_SECRET, TEST_JWT_ISSUER, _Revocations(True))

    with pytest.raises(InvalidTokenError, match="revocada"):
        await verifier.verify_active(access_token())


@pytest.mark.asyncio
async def test_active_session_is_accepted() -> None:
    verifier = AccessTokenVerifier(TEST_JWT_SECRET, TEST_JWT_ISSUER, _Revocations(False))

    verified = await verifier.verify_active(access_token())

    assert verified.username == "lucia"
