"""Errores de aplicación traducibles a Problem Details."""


class PaymentsError(Exception):
    """Error de negocio con un código estable para el cliente."""

    code = "internal_error"


class InvalidHistoryQueryError(PaymentsError):
    """El límite del historial es inválido."""

    code = "invalid_payload"


class PackageNotFoundError(PaymentsError):
    """El paquete no existe o ya no está a la venta."""

    code = "package_not_found"


class PurchaseNotFoundError(PaymentsError):
    """La compra no existe o pertenece a otro usuario."""

    code = "purchase_not_found"


class IdempotencyKeyConflictError(PaymentsError):
    """La clave de idempotencia ya se usó para comprar otro paquete."""

    code = "idempotency_key_conflict"


class PaymentProviderError(PaymentsError):
    """El proveedor de pagos no respondió o rechazó la operación."""

    code = "payment_provider_unavailable"


class PaymentProviderRejectedError(PaymentProviderError):
    """El proveedor respondió y rechazó la operación: se sabe que no se hizo."""


class RefundNotAllowedError(PaymentsError):
    """La compra no está aprobada, así que no hay nada que reembolsar."""

    code = "refund_not_allowed"


class RefundWindowExpiredError(PaymentsError):
    """Pasó el plazo para pedir el reembolso."""

    code = "refund_window_expired"


class PointsAlreadySpentError(PaymentsError):
    """El usuario ya no tiene los puntos de la compra que quiere reembolsar."""

    code = "points_already_spent"
