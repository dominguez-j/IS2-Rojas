from datetime import UTC, datetime, timedelta
from unittest.mock import AsyncMock
from uuid import uuid4

import pytest
from aiosmtplib.errors import SMTPResponseException

from app.adapter.outbound.integration import smtp_email_sender
from app.application.errors import PermanentDeliveryError
from app.application.model.recovery_email import RecoveryEmailRequest
from app.core.config import Settings


def request() -> RecoveryEmailRequest:
    return RecoveryEmailRequest(
        message_id=uuid4(),
        username="testuser",
        recipient="user@example.com",
        template_id="password-recovery",
        template_version=1,
        recovery_url="https://example.com/reset?token=secret",
        expires_at=datetime.now(UTC) + timedelta(minutes=10),
    )


@pytest.mark.asyncio
async def test_smtp_message_id_is_actually_in_sent_email(monkeypatch: pytest.MonkeyPatch) -> None:
    send = AsyncMock()
    monkeypatch.setattr(smtp_email_sender.aiosmtplib, "send", send)

    sender = smtp_email_sender.SmtpEmailSender(Settings(_env_file=None))
    message_id = await sender.send_password_recovery(request())

    assert send.await_args.args[0]["Message-ID"] == message_id


@pytest.mark.asyncio
async def test_smtp_message_contains_branded_html_and_plain_text_fallback(
    monkeypatch: pytest.MonkeyPatch,
) -> None:
    send = AsyncMock()
    monkeypatch.setattr(smtp_email_sender.aiosmtplib, "send", send)

    await smtp_email_sender.SmtpEmailSender(Settings(_env_file=None)).send_password_recovery(
        request()
    )

    message = send.await_args.args[0]
    plain = message.get_body(preferencelist=("plain",)).get_content()
    html = message.get_body(preferencelist=("html",)).get_content()
    images = [part for part in message.walk() if part.get_content_maintype() == "image"]

    assert "https://example.com/reset?token=secret" in plain
    assert "Si no solicitaste este cambio" in plain
    assert "¡Hola, testuser!" in html
    assert "Restablecer contraseña" in html
    assert "#2DD4A8" in html
    assert "#FFFFFF" in html
    assert 'href="https://example.com/reset?token=secret"' in html
    assert "Si no solicitaste este cambio" in html
    assert len(images) == 1
    assert images[0]["Content-ID"] == "<discordia-recovery-header>"
    assert images[0].get_content_disposition() == "inline"
    assert images[0].get_filename() is None
    assert 'width="310" height="100"' in html


@pytest.mark.asyncio
@pytest.mark.parametrize("code,permanent", [(421, False), (550, True)])
async def test_smtp_response_is_classified_by_code(
    monkeypatch: pytest.MonkeyPatch, code: int, permanent: bool
) -> None:
    send = AsyncMock(side_effect=SMTPResponseException(code, "rejected"))
    monkeypatch.setattr(smtp_email_sender.aiosmtplib, "send", send)
    expected_error = PermanentDeliveryError if permanent else SMTPResponseException

    with pytest.raises(expected_error):
        await smtp_email_sender.SmtpEmailSender(Settings(_env_file=None)).send_password_recovery(
            request()
        )
