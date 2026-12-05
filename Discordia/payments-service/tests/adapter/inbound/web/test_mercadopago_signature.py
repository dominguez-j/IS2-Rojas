from app.adapter.inbound.web.mercadopago_signature import MercadoPagoSignatureVerifier
from tests.support import TEST_WEBHOOK_SECRET, webhook_signature


def _verifier(secret: str = TEST_WEBHOOK_SECRET) -> MercadoPagoSignatureVerifier:
    return MercadoPagoSignatureVerifier(secret)


def test_accepts_a_signature_made_with_the_webhook_secret() -> None:
    signature = webhook_signature("123", "req-1")

    assert _verifier().is_valid(signature=signature, request_id="req-1", data_id="123")


def test_alphanumeric_ids_are_signed_in_lowercase() -> None:
    signature = webhook_signature("ORD01ABC", "req-1")

    assert _verifier().is_valid(signature=signature, request_id="req-1", data_id="ORD01ABC")


def test_rejects_a_signature_made_with_another_secret() -> None:
    signature = webhook_signature("123", "req-1", secret="otro-secreto")

    assert not _verifier().is_valid(signature=signature, request_id="req-1", data_id="123")


def test_rejects_a_signature_for_another_payment_or_request() -> None:
    signature = webhook_signature("123", "req-1")

    assert not _verifier().is_valid(signature=signature, request_id="req-1", data_id="999")
    assert not _verifier().is_valid(signature=signature, request_id="req-2", data_id="123")


def test_rejects_malformed_signatures() -> None:
    for signature in ("", "garbage", "ts=1", "v1=abc", "ts=,v1="):
        assert not _verifier().is_valid(signature=signature, request_id="req-1", data_id="123")


def test_without_a_configured_secret_every_notification_is_rejected() -> None:
    signature = webhook_signature("123", "req-1", secret="")

    assert not _verifier("").is_valid(signature=signature, request_id="req-1", data_id="123")
