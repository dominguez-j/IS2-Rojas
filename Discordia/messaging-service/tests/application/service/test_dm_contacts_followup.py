"""Tests del reenvío de avisos de un usuario a sus contactos de DM."""

from unittest.mock import AsyncMock
from uuid import uuid4

import pytest

from app.application.model.notification import (
    CallRefreshFrame,
    PresenceRefreshFrame,
    ServerAudience,
    ThumbnailRefreshFrame,
    UserAudience,
)
from app.application.service.notifications.command import Notification
from app.application.service.notifications.dm_contacts import (
    CombinedFollowup,
    NotifyDmContacts,
)


class Contacts:
    def __init__(self, contacts: dict[str, list[str]]) -> None:
        self._contacts = contacts
        self.limits: list[int] = []

    async def contacts(self, username: str, limit: int) -> list[str]:
        self.limits.append(limit)
        return self._contacts.get(username, [])[:limit]


def _owner(frame) -> Notification:
    return Notification(audience=UserAudience(username=frame.username), frame=frame)


@pytest.mark.asyncio
async def test_forwards_thumbnail_and_presence_to_each_dm_contact() -> None:
    publisher = AsyncMock()
    publisher.publish_to_user.return_value = True
    contacts = Contacts({"ana": ["bruno", "carla"]})
    event_id = uuid4()
    presence = PresenceRefreshFrame(username="ana")
    thumbnail = ThumbnailRefreshFrame(username="ana")

    await NotifyDmContacts(lambda: contacts, publisher, limit=50).execute(
        event_id, [_owner(presence), _owner(thumbnail)]
    )

    sent = [call.args for call in publisher.publish_to_user.await_args_list]
    assert sent == [
        ("bruno", event_id, presence),
        ("carla", event_id, presence),
        ("bruno", event_id, thumbnail),
        ("carla", event_id, thumbnail),
    ]
    assert contacts.limits == [50, 50]


@pytest.mark.asyncio
async def test_ignores_other_notices_and_works_without_contacts() -> None:
    publisher = AsyncMock()
    contacts = Contacts({"ana": ["bruno"]})
    notices = [
        Notification(
            audience=ServerAudience(serverId=uuid4()), frame=PresenceRefreshFrame(username="ana")
        ),
        Notification(
            audience=UserAudience(username="bruno"), frame=PresenceRefreshFrame(username="ana")
        ),
        Notification(audience=UserAudience(username="ana"), frame=CallRefreshFrame(callId=uuid4())),
    ]

    await NotifyDmContacts(lambda: contacts, publisher).execute(uuid4(), notices)
    await NotifyDmContacts(lambda: None, publisher).execute(
        uuid4(), [_owner(PresenceRefreshFrame(username="ana"))]
    )

    publisher.publish_to_user.assert_not_awaited()


@pytest.mark.asyncio
async def test_combined_followup_runs_every_step_even_if_one_fails() -> None:
    failing = AsyncMock()
    failing.execute.side_effect = RuntimeError("broker caído")
    working = AsyncMock()
    notices = [_owner(PresenceRefreshFrame(username="ana"))]

    await CombinedFollowup([failing, working]).execute(uuid4(), notices)

    working.execute.assert_awaited_once()
