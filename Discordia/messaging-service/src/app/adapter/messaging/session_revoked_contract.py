"""Contrato del evento de revocación de sesión emitido por el Gateway."""

from uuid import UUID

from pydantic import AwareDatetime, BaseModel, ConfigDict


class SessionRevokedEvent(BaseModel):
    """Aviso de que el Gateway revocó la sesión indicada por `session_id`."""

    model_config = ConfigDict(extra="forbid", strict=True)

    event_id: UUID
    session_id: UUID
    occurred_at: AwareDatetime
