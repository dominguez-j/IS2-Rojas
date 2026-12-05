from collections.abc import Collection, Mapping
from datetime import datetime
from typing import Protocol
from uuid import UUID

from app.application.model.mentions import MentionToken
from app.application.model.message import Message, MessageReaction


class MessageRepository(Protocol):
    """Persistencia de mensajes e historial."""

    async def save(self, message: Message) -> Message:
        """Persiste el mensaje y devuelve la copia con `seq` asignado."""
        ...

    async def save_if_absent(self, message: Message) -> tuple[Message, bool]:
        """Persiste el mensaje si su `(author, nonce)` no existe.

        Devuelve el mensaje persistido (nuevo o existente) y si esta llamada lo insertó.
        La operación debe ser atómica: dos llamadas concurrentes con la misma clave no pueden
        crear filas duplicadas ni propagar una violación del índice único.
        """
        ...

    async def save_channel_message_if_absent(self, message: Message) -> tuple[Message, bool]:
        """Igual que `save_if_absent`, pero rechaza la escritura si el canal fue purgado.

        La comprobación de la guarda y el insert deben ser atómicos respecto de la purga de
        `channel.deleted`; si la purga gana, el mensaje no se inserta.
        """
        ...

    async def find_by_author_and_nonce(
        self,
        author_username: str,
        nonce: UUID,
    ) -> Message | None:
        """Busca un mensaje previo del mismo autor con el mismo nonce (idempotencia)."""
        ...

    async def find_by_id(self, message_id: UUID) -> Message | None:
        """Busca un mensaje por id (editar/eliminar)."""
        ...

    async def update_content(
        self,
        message_id: UUID,
        *,
        content: str,
        edited_at: datetime,
        mentions: tuple[MentionToken, ...] = (),
        mention_recipients: tuple[str, ...] = (),
    ) -> Message | None:
        """Reemplaza el contenido y la metadata de menciones; `None` si el mensaje no existe."""
        ...

    async def mark_deleted(
        self,
        message_id: UUID,
        *,
        deleted_by: str,
        deleted_at: datetime,
    ) -> Message | None:
        """Marca el borrado lógico y devuelve el mensaje actualizado; `None` si no existe."""
        ...

    async def list_by_scope(
        self,
        scope_type: str,
        scope_id: UUID,
        *,
        before: int | None = None,
        after: int | None = None,
        limit: int,
        include_deleted: bool = False,
    ) -> list[Message]:
        """Lista mensajes de un ámbito en orden cronológico ascendente.

        `before` y `after` son exclusivos y mutuamente excluyentes. Sin cursores devuelve los
        últimos `limit` mensajes. `include_deleted` conserva los tombstones (catch-up por WS).
        """
        ...

    async def list_changes_by_scope(
        self,
        scope_type: str,
        scope_id: UUID,
        *,
        after_seq: int,
        after_change_seq: int,
        limit: int,
        include_deleted: bool = True,
    ) -> list[Message]:
        """Mensajes nuevos o modificados después de los dos cursores de reconexión.

        Devuelve las filas con `seq > after_seq` o `change_seq > after_change_seq`, ordenadas
        por `change_seq` ascendente. Incluye ediciones y tombstones de mensajes viejos.
        """
        ...

    async def search_by_scope_ids(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        query: str | None = None,
        author: str | None = None,
        limit: int,
        offset: int = 0,
    ) -> list[Message]:
        """Busca mensajes vigentes en varios ámbitos, del más nuevo al más viejo.

        `query` se compara como subcadena sin distinguir mayúsculas; `author` es un username
        exacto. Sin `query` ni `author` la implementación no debe usarse: el servicio valida
        que al menos uno esté presente.
        """
        ...

    async def count_by_scope_ids(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        query: str | None = None,
        author: str | None = None,
    ) -> int:
        """Cuenta los mensajes que devolvería `search_by_scope_ids` sin paginar."""
        ...

    async def latest_by_scope(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
    ) -> dict[UUID, Message]:
        """Último mensaje vigente de cada ámbito; los ámbitos sin mensajes no aparecen."""
        ...

    async def unread_counts_by_scope(
        self,
        scope_type: str,
        username: str,
        scope_ids: Collection[UUID],
        read_positions: Mapping[UUID, int],
    ) -> dict[UUID, int]:
        """Cantidad de mensajes de otros autores con `seq` mayor a la posición de lectura."""
        ...

    async def last_seq_by_scope(
        self,
        scope_type: str,
        scope_ids: Collection[UUID],
        *,
        exclude_author: str | None = None,
    ) -> dict[UUID, int]:
        """Último `seq` vigente de cada ámbito; los ámbitos sin mensajes no aparecen.

        `exclude_author` ignora los mensajes de ese usuario (los propios no son no leídos).
        """
        ...

    async def unread_mention_counts(
        self,
        username: str,
        read_positions: Mapping[UUID, int],
    ) -> dict[UUID, int]:
        """Cantidad de mensajes con mención vigente por canal, después de la lectura.

        Un mensaje cuenta una sola vez aunque tenga varias menciones al mismo usuario.
        """
        ...

    async def mark_scope_deleted_and_purge(self, scope_type: str, scope_id: UUID) -> int:
        """Marca el ámbito como eliminado y borra sus mensajes en una sola transacción.

        La marca debe impedir que un envío concurrente inserte un mensaje después de la purga.
        Devuelve cuántos mensajes borró.
        """
        ...

    async def investigation_activity(
        self,
        *,
        username: str | None,
        channel_ids: Collection[UUID],
        limit: int,
    ) -> tuple[int, list[Message]]:
        """Resume actividad vigente en canales para un expediente de staff."""
        ...

    async def toggle_reaction(
        self,
        message_id: UUID,
        *,
        username: str,
        emoji: str,
    ) -> MessageReaction:
        """Alterna la reacción propia y devuelve el resumen vigente del emoji."""
        ...
