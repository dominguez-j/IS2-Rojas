"""Contenedor de dependencias de los adaptadores web."""

from dataclasses import dataclass
from typing import Protocol

from app.adapter.inbound.web.mercadopago_signature import MercadoPagoSignatureVerifier
from app.application.port.inbound.points import (
    CreatePurchase,
    GetPointsBalance,
    GetPurchase,
    ListPointPackages,
    ListPointsHistory,
    ProcessPaymentNotification,
    RequestRefund,
)
from app.core.security import AccessTokenVerifier


@dataclass(frozen=True, slots=True)
class PaymentsDependencies:
    list_point_packages: ListPointPackages
    get_points_balance: GetPointsBalance
    list_points_history: ListPointsHistory
    create_purchase: CreatePurchase
    get_purchase: GetPurchase
    request_refund: RequestRefund
    process_payment_notification: ProcessPaymentNotification
    token_verifier: AccessTokenVerifier
    webhook_signature_verifier: MercadoPagoSignatureVerifier


class DependenciesProvider(Protocol):
    def __call__(self) -> PaymentsDependencies: ...
