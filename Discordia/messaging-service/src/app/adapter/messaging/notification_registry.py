"""Catálogo explícito de grupos, contratos y comandos de avisos."""

import re
from collections.abc import Callable, Iterable, Sequence
from dataclasses import dataclass
from typing import Protocol
from uuid import UUID

from app.adapter.messaging.notification_contracts import SourceNotification
from app.adapter.messaging.server_membership_contracts import USER_SERVERS_MEMBERSHIP_RESPONSE_QUEUE
from app.adapter.messaging.server_membership_notifications import MembershipNotificationRegistration
from app.application.port.outbound.server_membership_requests import (
    ServerMembershipRequestPublisher,
)
from app.application.service.notifications.call import CallUpdated, RefreshCall
from app.application.service.notifications.command import (
    Notification,
    NotificationCommand,
    NotificationFollowup,
)
from app.application.service.notifications.dm_contacts import CombinedFollowup
from app.application.service.notifications.presence import PresenceStateChanged, RefreshPresence
from app.application.service.notifications.server_membership import (
    RequestServerNotificationAudience,
)
from app.application.service.notifications.thumbnail import RefreshThumbnail, ThumbnailUpdated
from app.application.service.notifications.voice_room import (
    ParticipantsChanged,
    RefreshVoiceParticipants,
)
from app.application.service.presence import PresenceService

_SEGMENT = re.compile(r"[a-z0-9][a-z0-9-]*")


@dataclass(frozen=True, slots=True)
class NotificationGroup:
    source: str
    name: str
    queue: str
    versions: frozenset[int]

    @property
    def key(self) -> str:
        return f"{self.source}.{self.name}"

    @property
    def bindings(self) -> tuple[str, ...]:
        return tuple(f"{self.source}.{self.name}.*.v{v}" for v in sorted(self.versions))


@dataclass(frozen=True, slots=True)
class NotificationRoute:
    source: str
    group: str
    type: str
    version: int

    @property
    def key(self) -> str:
        return f"{self.source}.{self.group}.{self.type}.v{self.version}"


class RegisteredNotification(Protocol):
    @property
    def route(self) -> NotificationRoute: ...

    async def execute(self, body: bytes) -> tuple[UUID, Sequence[Notification]]: ...

    async def after_publish(self, event_id: UUID, notices: Sequence[Notification]) -> None: ...


@dataclass(frozen=True, slots=True)
class NotificationRegistration[Payload]:
    route: NotificationRoute
    model: type[SourceNotification[Payload]]
    command: NotificationCommand[Payload]
    followup: NotificationFollowup | None = None

    async def execute(self, body: bytes) -> tuple[UUID, Sequence[Notification]]:
        event = self.model.model_validate_json(body)
        if (event.source, event.type, event.version) != (
            self.route.source,
            self.route.type,
            self.route.version,
        ):
            raise ValueError("El contrato no coincide con la clave de publicación")
        return event.event_id, await self.command.execute(event.payload)

    async def after_publish(self, event_id: UUID, notices: Sequence[Notification]) -> None:
        if self.followup is not None:
            await self.followup.execute(event_id, notices)


class NotificationRegistry:
    def __init__(
        self, groups: Iterable[NotificationGroup], entries: Iterable[RegisteredNotification]
    ) -> None:
        self._groups: dict[tuple[str, str], NotificationGroup] = {}
        self._entries: dict[str, RegisteredNotification] = {}
        queues: set[str] = set()
        for group in groups:
            group_key = (group.source, group.name)
            if (
                not all(_SEGMENT.fullmatch(part) for part in group_key)
                or not group.queue
                or not group.versions
                or any(version < 1 for version in group.versions)
            ):
                raise ValueError(f"Grupo de avisos inválido: {group_key}")
            if group_key in self._groups or group.queue in queues:
                raise ValueError(f"Grupo o cola de avisos duplicados: {group_key}")
            self._groups[group_key] = group
            queues.add(group.queue)

        for entry in entries:
            route = entry.route
            group = self._groups.get((route.source, route.group))
            if (
                group is None
                or route.version not in group.versions
                or not _SEGMENT.fullmatch(route.type)
            ):
                raise ValueError(f"Ruta de aviso sin enlace válido: {route.key}")
            if route.key in self._entries:
                raise ValueError(f"Ruta de aviso duplicada: {route.key}")
            self._entries[route.key] = entry

    @property
    def groups(self) -> tuple[NotificationGroup, ...]:
        return tuple(self._groups.values())

    def select_groups(self, keys: list[str] | None) -> tuple[NotificationGroup, ...]:
        if keys is None:
            return self.groups
        groups = {group.key: group for group in self.groups}
        unknown = sorted(set(keys) - groups.keys())
        if unknown:
            raise ValueError(f"Grupos de avisos desconocidos: {', '.join(unknown)}")
        return tuple(groups[key] for key in dict.fromkeys(keys))

    def resolve(self, queue: str, routing_key: str) -> RegisteredNotification | None:
        entry = self._entries.get(routing_key)
        if entry is None:
            return None
        group = self._groups[(entry.route.source, entry.route.group)]
        return entry if group.queue == queue else None


def build_notification_registry(
    membership_requests: ServerMembershipRequestPublisher | None = None,
    presence: Callable[[], PresenceService | None] = lambda: None,
    dm_contacts: NotificationFollowup | None = None,
) -> NotificationRegistry:
    """`dm_contacts` lleva la miniatura y el estado también a los contactos de DM del dueño."""
    followups: list[NotificationFollowup] = []
    if membership_requests is not None:
        followups.append(RequestServerNotificationAudience(membership_requests))
    if dm_contacts is not None:
        followups.append(dm_contacts)
    user_followup = CombinedFollowup(followups) if followups else None
    return NotificationRegistry(
        [
            NotificationGroup(
                "users", "profile", "messaging.realtime.users.profile", frozenset({1})
            ),
            NotificationGroup(
                "users", "presence", "messaging.realtime.users.presence", frozenset({1})
            ),
            NotificationGroup(
                "server", "membership", USER_SERVERS_MEMBERSHIP_RESPONSE_QUEUE, frozenset({1})
            ),
            NotificationGroup("voice", "calls", "messaging.realtime.voice.calls", frozenset({1})),
            NotificationGroup("voice", "rooms", "messaging.realtime.voice.rooms", frozenset({1})),
        ],
        [
            NotificationRegistration(
                NotificationRoute("users", "profile", "thumbnail-updated", 1),
                SourceNotification[ThumbnailUpdated],
                RefreshThumbnail(),
                user_followup,
            ),
            NotificationRegistration(
                NotificationRoute("users", "presence", "state-changed", 1),
                SourceNotification[PresenceStateChanged],
                RefreshPresence(presence),
                user_followup,
            ),
            MembershipNotificationRegistration(
                NotificationRoute("server", "membership", "user-servers-response", 1)
            ),
            NotificationRegistration(
                NotificationRoute("voice", "calls", "call-updated", 1),
                SourceNotification[CallUpdated],
                RefreshCall(),
            ),
            NotificationRegistration(
                NotificationRoute("voice", "rooms", "participants-changed", 1),
                SourceNotification[ParticipantsChanged],
                RefreshVoiceParticipants(),
            ),
        ],
    )
