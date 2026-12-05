from typing import Protocol

from app.application.model.server_membership import UserServersMembershipQuery


class ServerMembershipRequestPublisher(Protocol):
    """Publica una solicitud descartable sin esperar la respuesta de Server Service."""

    async def request_memberships(self, query: UserServersMembershipQuery) -> bool: ...
