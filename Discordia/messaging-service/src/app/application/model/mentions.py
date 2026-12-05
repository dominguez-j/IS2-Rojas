"""Menciones en mensajes de canal: sintaxis, resolución y destinatarios.

La sintaxis es la de Discord en texto plano: `@usuario`, `@rol` y `@everyone`. El contenido se
guarda sin transformar; este módulo solo produce la metadata estructurada que se persiste y se
expone en los frames. La resolución de miembros y roles es responsabilidad de Server Service.
"""

from collections.abc import Mapping
from dataclasses import dataclass

MENTION_USER = "user"
MENTION_ROLE = "role"
MENTION_EVERYONE = "everyone"
EVERYONE_TARGET = "everyone"

MAX_MENTION_TOKENS = 25

# Caracteres que pueden formar parte de un username canónico.
_USERNAME_CHARS = frozenset("abcdefghijklmnopqrstuvwxyz0123456789._-")
# Un `@` precedido por uno de estos caracteres es parte de otra palabra (por ejemplo un email).
_WORD_CHARS = _USERNAME_CHARS | frozenset("abcdefghijklmnopqrstuvwxyz0123456789")


@dataclass(frozen=True, slots=True)
class MentionToken:
    """Mención reconocida, tal como se guarda para renderizar el mensaje."""

    kind: str
    target: str


@dataclass(frozen=True, slots=True)
class MentionDirectory:
    """Miembros y roles que el autor puede mencionar en un canal.

    `members` mapea el username canónico a los nombres de sus roles vigentes. `roles` contiene
    solo los roles mencionables (sin `@everyone`).
    """

    members: Mapping[str, tuple[str, ...]]
    roles: tuple[str, ...]
    can_mention_everyone: bool


@dataclass(frozen=True, slots=True)
class MentionPlan:
    """Tokens para el payload y destinatarios resueltos para notificar."""

    tokens: tuple[MentionToken, ...] = ()
    recipients: tuple[str, ...] = ()


EMPTY_MENTION_PLAN = MentionPlan()


def parse_mentions(
    content: str,
    directory: MentionDirectory,
    *,
    author_username: str,
) -> MentionPlan:
    """Resuelve las menciones de un mensaje contra el directorio del canal.

    Reglas:
    - `@usuario` gana sobre un nombre de rol con el mismo texto.
    - Los roles se resuelven por coincidencia más larga para admitir nombres con espacios.
    - `@everyone` solo es mención si el autor tiene `mention_everyone`; si no, queda texto plano.
    - El autor nunca es destinatario de su propia mención.
    - Se deduplican tokens y destinatarios y se cortan los tokens al máximo permitido.
    """
    author = author_username.strip().lower()
    members = {
        username.lower(): (username, role_names)
        for username, role_names in directory.members.items()
    }
    roles = sorted(directory.roles, key=len, reverse=True)

    tokens: list[MentionToken] = []
    recipients: list[str] = []
    seen_tokens: set[tuple[str, str]] = set()
    seen_recipients: set[str] = set()

    index = 0
    length = len(content)
    while index < length and len(tokens) < MAX_MENTION_TOKENS:
        at = content.find("@", index)
        if at == -1:
            break
        if at > 0 and content[at - 1].lower() in _WORD_CHARS:
            index = at + 1
            continue

        candidate_end = at + 1
        while candidate_end < length and content[candidate_end].lower() in _USERNAME_CHARS:
            candidate_end += 1
        candidate = content[at + 1 : candidate_end]

        username, matched_length = _match_username(candidate, members)
        if username is not None:
            canonical, role_names = members[username]
            _add_token(tokens, seen_tokens, MENTION_USER, canonical)
            if canonical.lower() != author:
                _add_recipient(recipients, seen_recipients, canonical)
            index = at + 1 + matched_length
            continue

        everyone_length = _match_everyone(candidate)
        if everyone_length is not None:
            if directory.can_mention_everyone:
                _add_token(tokens, seen_tokens, MENTION_EVERYONE, EVERYONE_TARGET)
                for member in directory.members:
                    if member.lower() != author:
                        _add_recipient(recipients, seen_recipients, member)
            index = at + 1 + everyone_length
            continue

        role, role_end = _match_role(content, at + 1, roles)
        if role is not None:
            _add_token(tokens, seen_tokens, MENTION_ROLE, role)
            for member, role_names in directory.members.items():
                if member.lower() != author and any(
                    name.lower() == role.lower() for name in role_names
                ):
                    _add_recipient(recipients, seen_recipients, member)
            index = role_end
            continue

        index = at + 1

    return MentionPlan(tokens=tuple(tokens), recipients=tuple(recipients))


def _match_username(
    candidate: str, members: Mapping[str, tuple[str, tuple[str, ...]]]
) -> tuple[str | None, int]:
    """Devuelve el username canónico y cuántos caracteres consumió del candidato.

    Si el candidato completo no es un miembro, se descartan signos finales de puntuación para
    reconocer el caso habitual `@ana.` o `@ana,`.
    """
    exact = candidate.lower()
    if exact in members:
        return exact, len(candidate)
    trimmed = candidate.rstrip("._-")
    if trimmed and trimmed != candidate and trimmed.lower() in members:
        return trimmed.lower(), len(trimmed)
    return None, 0


def _match_everyone(candidate: str) -> int | None:
    trimmed = candidate.rstrip("._-")
    if trimmed.lower() == EVERYONE_TARGET:
        return len(trimmed)
    return None


def _match_role(content: str, start: int, roles: list[str]) -> tuple[str | None, int]:
    lowered = content.lower()
    for role in roles:
        if not role:
            continue
        if not lowered.startswith(role.lower(), start):
            continue
        end = start + len(role)
        if end == len(content) or not _is_role_boundary(content[end]):
            return role, end
    return None, start


def _is_role_boundary(character: str) -> bool:
    return character.isalnum() or character == "_"


def _add_token(
    tokens: list[MentionToken],
    seen: set[tuple[str, str]],
    kind: str,
    target: str,
) -> None:
    key = (kind, target)
    if key in seen:
        return
    seen.add(key)
    tokens.append(MentionToken(kind=kind, target=target))


def _add_recipient(recipients: list[str], seen: set[str], username: str) -> None:
    key = username.lower()
    if key in seen:
        return
    seen.add(key)
    recipients.append(username)
