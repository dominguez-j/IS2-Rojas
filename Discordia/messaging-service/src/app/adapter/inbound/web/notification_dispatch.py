"""Plantilla de entrega local y factories por audiencia. No publica mensajes AMQP."""

from abc import ABC, abstractmethod
from collections.abc import Callable
from dataclasses import dataclass
from typing import Protocol, final
from uuid import UUID

from fastapi import WebSocket

from app.application.model.notification import (
    Audience,
    ChannelAudience,
    NotificationFrame,
    ServerAudience,
    UserAudience,
)


@dataclass(frozen=True, slots=True)
class NotificationInterests:
    username: str
    subscriptions: frozenset[UUID]
    observations: frozenset[UUID]
    server_id: UUID | None


class NotificationConnections(Protocol):
    async def notification_targets(
        self, audience: Audience, includes: Callable[[NotificationInterests], bool]
    ) -> list[WebSocket]: ...

    async def send_notification(
        self, sockets: list[WebSocket], frame: NotificationFrame
    ) -> None: ...


class AudienceDispatcher[Target](ABC):
    def __init__(self, audience: Target, connections: NotificationConnections) -> None:
        self._audience = audience
        self._connections = connections

    @final
    async def dispatch(self, frame: NotificationFrame) -> None:
        targets = await self._connections.notification_targets(self._audience, self.includes)
        await self._connections.send_notification(targets, frame)

    @abstractmethod
    def includes(self, interests: NotificationInterests) -> bool: ...


class ChannelSubscribersDispatcher(AudienceDispatcher[ChannelAudience]):
    def includes(self, interests: NotificationInterests) -> bool:
        return self._audience.channel_id in interests.subscriptions


class ChannelObserversDispatcher(AudienceDispatcher[ChannelAudience]):
    def includes(self, interests: NotificationInterests) -> bool:
        channel = self._audience.channel_id
        return channel in interests.observations and channel not in interests.subscriptions


class ChannelAllDispatcher(AudienceDispatcher[ChannelAudience]):
    def includes(self, interests: NotificationInterests) -> bool:
        channel = self._audience.channel_id
        return channel in interests.subscriptions or channel in interests.observations


class ConnectedUserDispatcher(AudienceDispatcher[UserAudience]):
    def includes(self, interests: NotificationInterests) -> bool:
        return interests.username == self._audience.username


class ServerObserversDispatcher(AudienceDispatcher[ServerAudience]):
    def includes(self, interests: NotificationInterests) -> bool:
        return interests.server_id == self._audience.server_id


class ChannelDispatcherFactory:
    _dispatchers = {
        "subscribers": ChannelSubscribersDispatcher,
        "observers": ChannelObserversDispatcher,
        "all": ChannelAllDispatcher,
    }

    @classmethod
    def create(
        cls, audience: ChannelAudience, connections: NotificationConnections
    ) -> AudienceDispatcher[ChannelAudience]:
        return cls._dispatchers[audience.delivery](audience, connections)


class UserDispatcherFactory:
    @staticmethod
    def create(
        audience: UserAudience, connections: NotificationConnections
    ) -> AudienceDispatcher[UserAudience]:
        return ConnectedUserDispatcher(audience, connections)


class ServerDispatcherFactory:
    @staticmethod
    def create(
        audience: ServerAudience, connections: NotificationConnections
    ) -> AudienceDispatcher[ServerAudience]:
        return ServerObserversDispatcher(audience, connections)


class AudienceDispatcherFactory:
    _factories = {
        "channel": ChannelDispatcherFactory,
        "user": UserDispatcherFactory,
        "server": ServerDispatcherFactory,
    }

    @classmethod
    def create(cls, audience: Audience, connections: NotificationConnections) -> AudienceDispatcher:
        return cls._factories[audience.type].create(audience, connections)
