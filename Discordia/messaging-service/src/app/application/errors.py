"""Errores de aplicación traducibles a códigos del protocolo WebSocket."""


class MessagingError(Exception):
    """Error de negocio con un código estable para el cliente."""

    code = "internal_error"


class InvalidMessageContentError(MessagingError):
    """El contenido está vacío o no es válido."""

    code = "invalid_payload"


class UploadReservationUnavailable(MessagingError):
    code = "upload_reservation_unavailable"


class UploadReservationExpired(MessagingError):
    code = "upload_expired"


class UploadReservationConflict(MessagingError):
    code = "upload_idempotency_conflict"


class AttachmentUnavailableError(MessagingError):
    code = "attachment_unavailable"


class MessageTooLongError(MessagingError):
    """El contenido supera el máximo permitido."""

    code = "invalid_payload"


class ChannelNotFoundError(MessagingError):
    """El canal no existe (o fue eliminado)."""

    code = "channel_not_found"


class ChannelNotTextualError(MessagingError):
    """El canal es de voz y no acepta mensajes."""

    code = "channel_not_textual"


class ChannelAccessDeniedError(MessagingError):
    """El usuario no tiene el permiso requerido en el canal."""

    code = "forbidden"


class BlockedWordError(MessagingError):
    """El contenido contiene una palabra prohibida del servidor."""

    code = "blocked_word"


class TooManySubscriptionsError(MessagingError):
    """La conexión superó el máximo de canales suscritos."""

    code = "invalid_payload"


class InvalidHistoryQueryError(MessagingError):
    """Los cursores o el límite del historial son inválidos."""

    code = "invalid_payload"


class InvalidSearchQueryError(MessagingError):
    """La consulta de búsqueda no tiene texto ni autor, o sus parámetros son inválidos."""

    code = "invalid_payload"


class MessageNotFoundError(MessagingError):
    """El mensaje no existe (editar/eliminar)."""

    code = "not_found"


class NonceConflictError(MessagingError):
    """El nonce ya fue usado por el mismo autor en otro ámbito."""

    code = "nonce_conflict"


class MessagePersistenceError(MessagingError):
    """No se pudo persistir o recuperar el mensaje."""

    code = "internal_error"


class MentionDirectoryUnavailableError(MessagingError):
    """No se pudo resolver el directorio de menciones; el mensaje se envía sin metadata."""

    code = "mentions_unavailable"


class ChannelAccessUnavailableError(MessagingError):
    """No se pudo resolver la autorización contra Server Service."""

    code = "internal_error"


class ChannelBindingError(MessagingError):
    """No se pudo crear el binding del canal en el broker."""

    code = "internal_error"


class DmBindingError(MessagingError):
    """No se pudo crear el binding de DM del usuario en el broker."""

    code = "internal_error"


class ServerWatchDeniedError(MessagingError):
    code = "forbidden"


class ServerWatchNotFoundError(MessagingError):
    code = "server_not_found"


class ServerWatchUnavailableError(MessagingError):
    code = "internal_error"


class InvalidReadStateError(MessagingError):
    """La posición de lectura es inválida."""

    code = "invalid_payload"


class InvalidRecipientError(MessagingError):
    """El username del destinatario no tiene un formato válido."""

    code = "invalid_payload"


class CannotMessageSelfError(MessagingError):
    """Un usuario no puede enviarse un DM a sí mismo."""

    code = "invalid_payload"


class RecipientNotFoundError(MessagingError):
    """No existe una cuenta activa con el username del destinatario."""

    code = "recipient_not_found"


class DmBlockedError(MessagingError):
    """Alguna de las dos partes bloqueó a la otra."""

    code = "blocked"


class DmPolicyUnavailableError(MessagingError):
    """No se pudo consultar la política de contacto a User Service."""

    code = "internal_error"


class ConversationNotFoundError(MessagingError):
    """La conversación no existe o el usuario no participa en ella."""

    code = "conversation_not_found"


class MessageAccessDeniedError(MessagingError):
    """El usuario no es autor del mensaje ni tiene permiso para modificarlo."""

    code = "forbidden"


class InvalidReactionError(MessagingError):
    """El emoji de la reacción está vacío o excede el límite."""

    code = "invalid_payload"
