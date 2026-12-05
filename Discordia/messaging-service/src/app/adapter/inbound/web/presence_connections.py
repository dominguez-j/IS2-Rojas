"""Conexiones locales que esta réplica tiene que renovar en el estado de actividad compartido."""

from dataclasses import dataclass, field


@dataclass(slots=True)
class LocalPresenceConnections:
    _connections: dict[str, str] = field(default_factory=dict)

    def add(self, connection_id: str, username: str) -> None:
        self._connections[connection_id] = username

    def remove(self, connection_id: str) -> None:
        self._connections.pop(connection_id, None)

    def snapshot(self) -> list[tuple[str, str]]:
        """Pares (username, conexión) vigentes en esta réplica."""
        return [(username, connection_id) for connection_id, username in self._connections.items()]
