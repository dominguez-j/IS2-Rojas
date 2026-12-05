"""Read Gateway's principal over the trusted service boundary."""

import re
from dataclasses import dataclass
from uuid import UUID

from starlette.datastructures import Headers

USERNAME_HEADER = "X-Discordia-Username"
SESSION_HEADER = "X-Discordia-Session-Id"
INSTALLATION_HEADER = "X-Discordia-Installation-Id"
_USERNAME = re.compile(r"[a-z0-9._-]{3,22}")


class InvalidSession(Exception):
    """Gateway's principal is missing or malformed."""


@dataclass(frozen=True, slots=True)
class SessionIdentity:
    username: str
    session_id: UUID


def gateway_identity(headers: Headers) -> SessionIdentity:
    """Validate representation only; Gateway owns authentication and revocation."""
    usernames = headers.getlist(USERNAME_HEADER)
    sessions = headers.getlist(SESSION_HEADER)
    if len(usernames) != 1 or len(sessions) != 1 or not _USERNAME.fullmatch(usernames[0]):
        raise InvalidSession
    try:
        session_id = UUID(sessions[0])
        if str(session_id) != sessions[0]:
            raise ValueError
    except (ValueError, AttributeError) as error:
        raise InvalidSession from error
    return SessionIdentity(usernames[0], session_id)


def gateway_installation_id(headers: Headers) -> UUID:
    installations = headers.getlist(INSTALLATION_HEADER)
    if len(installations) != 1:
        raise InvalidSession
    try:
        installation = UUID(installations[0])
        if str(installation) != installations[0]:
            raise ValueError
    except ValueError as error:
        raise InvalidSession from error
    return installation
