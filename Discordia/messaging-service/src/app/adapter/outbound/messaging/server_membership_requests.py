"""Publicación unidireccional de consultas de membresías a Server Service."""

from faststream.rabbit import RabbitBroker, RabbitExchange

from app.adapter.messaging.server_membership_contracts import (
    USER_SERVERS_MEMBERSHIP_REQUEST_KEY,
    UserServersMembershipRequest,
)
from app.application.model.server_membership import UserServersMembershipQuery
from app.core.logging import get_logger

log = get_logger()


class RabbitServerMembershipRequestPublisher:
    def __init__(self, broker: RabbitBroker, exchange: RabbitExchange) -> None:
        self._broker = broker
        self._exchange = exchange

    async def request_memberships(self, query: UserServersMembershipQuery) -> bool:
        try:
            request = UserServersMembershipRequest.from_query(query)
            confirmation = await self._broker.publish(
                request.model_dump(by_alias=True, mode="json"),
                exchange=self._exchange,
                routing_key=USER_SERVERS_MEMBERSHIP_REQUEST_KEY,
                mandatory=False,
                persist=False,
                content_type="application/json",
                message_id=str(query.request_id),
            )
        except Exception:
            log.warning("membership_request_publish_failed", request_id=str(query.request_id))
            return False
        return confirmation is not False
