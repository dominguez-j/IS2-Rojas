import pytest

from app.core.security import AccessTokenVerifier, InvalidTokenError
from tests.support import TEST_JWT_ISSUER, TEST_JWT_SECRET, access_token


def _verifier() -> AccessTokenVerifier:
    return AccessTokenVerifier(TEST_JWT_SECRET, TEST_JWT_ISSUER)


def test_valid_token_returns_the_canonical_username() -> None:
    assert _verifier().verify(access_token(" Lucia ")) == "lucia"


def test_expired_token_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify(access_token(expires_in=-5))


def test_token_with_another_issuer_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify(access_token(issuer="https://attacker.example"))


def test_token_signed_with_another_secret_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify(access_token(secret="another-secret-that-is-32-bytes-long!"))


def test_token_with_an_invalid_subject_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify(access_token("ab"))


def test_garbage_token_is_rejected() -> None:
    with pytest.raises(InvalidTokenError):
        _verifier().verify("not-a-token")


def test_verifier_requires_a_long_enough_secret() -> None:
    with pytest.raises(ValueError):
        AccessTokenVerifier("short", TEST_JWT_ISSUER)
