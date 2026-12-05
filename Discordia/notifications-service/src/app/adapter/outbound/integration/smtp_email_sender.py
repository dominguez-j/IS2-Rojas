from datetime import UTC
from email.message import EmailMessage
from email.utils import make_msgid
from html import escape
from pathlib import Path

import aiosmtplib
from aiosmtplib.errors import SMTPRecipientsRefused, SMTPResponseException

from app.application.errors import PermanentDeliveryError
from app.application.model.recovery_email import RecoveryEmailRequest
from app.core.config import Settings
from app.core.logging import get_logger

log = get_logger(__name__)

_ASSET_DIRECTORY = Path(__file__).with_name("assets")
_RECOVERY_HEADER = (_ASSET_DIRECTORY / "password-recovery-header.png").read_bytes()


def _password_recovery_html(username: str, recovery_url: str, expiration: str) -> str:
    return f"""\
<!doctype html>
<html lang="es">
  <head>
    <meta charset="utf-8">
    <meta name="viewport" content="width=device-width, initial-scale=1">
    <title>Recuperá tu contraseña de Discordia</title>
  </head>
  <body style="margin:0; padding:0; background:#F5F7FA; color:#182033;">
    <div style="display:none; max-height:0; overflow:hidden; opacity:0;">
      Elegí una contraseña nueva para volver a Discordia.
    </div>
    <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0"
           style="width:100%; background:#F5F7FA;">
      <tr>
        <td align="center" style="padding:32px 16px;">
          <img src="cid:discordia-recovery-header" width="310" height="100"
               alt="Discordia"
               style="display:block; width:310px; max-width:82%; height:auto; border:0;
                      margin:0 auto 20px;">
          <table role="presentation" width="100%" cellspacing="0" cellpadding="0" border="0"
                 style="width:100%; max-width:620px; background:#FFFFFF;
                        border:1px solid #DDE3EC; border-radius:16px; overflow:hidden;
                        box-shadow:0 12px 30px rgba(24,32,51,0.08);">
            <tr>
              <td align="left" style="padding:38px 42px; font-family:Arial,sans-serif;">
                <h1 style="margin:0 0 14px; color:#182033; font-size:28px; line-height:36px;">
                  ¡Hola, {username}!
                </h1>
                <p style="margin:0 0 24px; color:#667085; font-size:16px;
                          line-height:24px;">
                  Recibimos una solicitud para restablecer la contraseña de tu cuenta de
                  <strong style="color:#12A982;">Discordia</strong>. Usá el botón para crear una
                  contraseña nueva.
                </p>
                <table role="presentation" cellspacing="0" cellpadding="0" border="0">
                  <tr>
                    <td bgcolor="#2DD4A8" style="border-radius:8px;">
                      <a href="{recovery_url}"
                         style="display:inline-block; padding:14px 24px; color:#0E0F13;
                                font-family:Arial,sans-serif; font-size:16px; font-weight:700;
                                text-decoration:none; border-radius:8px;">
                        Restablecer contraseña&nbsp;&nbsp;→
                      </a>
                    </td>
                  </tr>
                </table>
                <p style="margin:22px 0 0; color:#667085; font-size:14px; line-height:21px;">
                  ◷&nbsp; Este enlace vence el
                  <strong style="color:#12A982;">{expiration}</strong> por tu seguridad.
                </p>
                <table role="presentation" width="100%" cellspacing="0" cellpadding="0"
                       border="0" style="margin-top:24px; background:#EDFBF7;
                                           border:1px solid #BDEFE1; border-radius:10px;">
                  <tr>
                    <td align="left" style="padding:17px; color:#667085; font-size:14px;
                                             line-height:21px;">
                      <strong style="color:#0D8D6D;">Si no solicitaste este cambio,</strong><br>
                      Ignorá este correo. Tu contraseña actual seguirá siendo válida.
                    </td>
                  </tr>
                </table>
                <p style="margin:24px 0 8px; color:#7A8497; font-size:13px; line-height:20px;">
                  Si el botón no funciona, copiá y pegá este enlace en tu navegador:
                </p>
                <p style="margin:0; padding:13px 15px; background:#F8FAFC;
                          border:1px solid #DDE3EC; border-radius:8px; font-size:12px;
                          line-height:18px; word-break:break-all;">
                  <a href="{recovery_url}" style="color:#2DD4A8; text-decoration:none;">
                    {recovery_url}
                  </a>
                </p>
                <p style="margin:24px 0 0; color:#667085; font-size:13px; line-height:21px;">
                  🔒 Por tu seguridad, nunca compartas este enlace. Nuestro equipo jamás te
                  pedirá tu contraseña.<br><br>
                  Saludos,<br><strong style="color:#475467;">El equipo de Discordia</strong>
                </p>
              </td>
            </tr>
            <tr>
              <td align="center" style="padding:18px 28px; background:#F8FAFC;
                                         border-top:1px solid #E4E8EF; color:#98A2B3;
                                         font-family:Arial,sans-serif; font-size:11px;
                                         line-height:17px;">
                Mensaje automático de Discordia · No respondas a este correo
              </td>
            </tr>
          </table>
        </td>
      </tr>
    </table>
  </body>
</html>
"""


class SmtpEmailSender:
    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    async def send_password_recovery(self, request: RecoveryEmailRequest) -> str:
        recovery_url = str(request.recovery_url)
        safe_recovery_url = escape(recovery_url, quote=True)
        safe_username = escape(request.username)
        expiration = request.expires_at.astimezone(UTC).strftime("%d/%m/%Y a las %H:%M UTC")
        message = EmailMessage()
        message["From"] = self._settings.smtp_from_email
        message["To"] = str(request.recipient)
        message["Subject"] = "Recuperá tu contraseña de Discordia"
        message["Message-ID"] = make_msgid()
        message.set_content(
            f"Hola, {request.username}.\n\n"
            "Recibimos una solicitud para cambiar la contraseña de tu cuenta.\n"
            "Abrí este enlace para elegir una contraseña nueva:\n\n"
            f"{recovery_url}\n\n"
            f"El enlace vence el {expiration}.\n\n"
            "Si no solicitaste este cambio, podés ignorar este correo. "
            "Tu contraseña actual seguirá siendo válida."
        )
        message.add_alternative(
            _password_recovery_html(safe_username, safe_recovery_url, expiration),
            subtype="html",
        )
        html_part = message.get_body(preferencelist=("html",))
        assert html_part is not None
        html_part.add_related(
            _RECOVERY_HEADER,
            maintype="image",
            subtype="png",
            cid="<discordia-recovery-header>",
            disposition="inline",
        )
        username = self._settings.smtp_username or None
        password = self._settings.smtp_password.get_secret_value() or None
        try:
            await aiosmtplib.send(
                message,
                hostname=self._settings.smtp_host,
                port=self._settings.smtp_port,
                username=username,
                password=password,
                start_tls=self._settings.smtp_start_tls,
                timeout=10,
            )
        except SMTPResponseException as error:
            log.warning(
                "email.recovery.smtp_rejected",
                message_id=str(request.message_id),
                outcome="rejected",
                provider_status_code=error.code,
                error_type=type(error).__name__,
            )
            if 500 <= error.code < 600:
                raise PermanentDeliveryError("SMTP permanent rejection") from error
            raise
        except SMTPRecipientsRefused as error:
            log.warning(
                "email.recovery.smtp_recipient_refused",
                message_id=str(request.message_id),
                outcome="rejected",
                provider_status_codes=sorted({item.code for item in error.recipients}),
                error_type=type(error).__name__,
            )
            if error.recipients and all(500 <= item.code < 600 for item in error.recipients):
                raise PermanentDeliveryError("SMTP recipients permanently refused") from error
            raise
        return str(message["Message-ID"])
