from dataclasses import replace
from datetime import UTC, datetime
from uuid import UUID, uuid4

import pytest

from app.application.model.message import SCOPE_DM
from app.application.service.purge_channel_messages import PurgeChannelMessagesService
from tests.support import FakeMessageRepository, stored_message

CHANNEL_ID = UUID("3f8a9f0e-4b8e-4f5c-9d2a-1b2c3d4e5f60")


@pytest.mark.asyncio
async def test_purges_all_messages_of_the_channel_including_tombstones() -> None:
    repository = FakeMessageRepository()
    repository.seed(
        stored_message(seq=1, channel_id=CHANNEL_ID, content="visible"),
        stored_message(
            seq=2,
            channel_id=CHANNEL_ID,
            content="borrado",
            deleted_at=datetime.now(UTC),
        ),
    )
    service = PurgeChannelMessagesService(repository)

    deleted = await service.execute(CHANNEL_ID)

    assert deleted == 2
    assert repository.saved == []


@pytest.mark.asyncio
async def test_does_not_touch_other_channels_or_dms() -> None:
    repository = FakeMessageRepository()
    other_channel = uuid4()
    repository.seed(
        stored_message(seq=1, channel_id=CHANNEL_ID),
        stored_message(seq=2, channel_id=other_channel),
        replace(stored_message(seq=3, channel_id=CHANNEL_ID), scope_type=SCOPE_DM),
    )
    service = PurgeChannelMessagesService(repository)

    deleted = await service.execute(CHANNEL_ID)

    assert deleted == 1
    assert [(message.scope_type, message.seq) for message in repository.saved] == [
        ("channel", 2),
        ("dm", 3),
    ]


@pytest.mark.asyncio
async def test_purging_an_already_purged_channel_is_idempotent() -> None:
    repository = FakeMessageRepository()
    repository.seed(stored_message(seq=1, channel_id=CHANNEL_ID))
    service = PurgeChannelMessagesService(repository)

    assert await service.execute(CHANNEL_ID) == 1
    assert await service.execute(CHANNEL_ID) == 0
