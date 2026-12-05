import asyncio

import pytest
from faststream.rabbit import RabbitExchange, RabbitQueue

from app.adapter.messaging.dm_user_bindings import RabbitDmUserEventBindings
from app.adapter.messaging.topology import dm_user_routing_key
from app.application.errors import DmBindingError


class _FakeQueue:
    def __init__(self, *, fail_bind: bool = False, fail_unbind: bool = False) -> None:
        self.bindings: list[str] = []
        self.binds: list[str] = []
        self.unbinds: list[str] = []
        self.fail_bind = fail_bind
        self.fail_unbind = fail_unbind

    async def bind(self, exchange: object, routing_key: str, *, robust: bool = True) -> None:
        if self.fail_bind:
            raise RuntimeError("bind failed")
        self.binds.append(routing_key)
        if routing_key not in self.bindings:
            self.bindings.append(routing_key)

    async def unbind(self, exchange: object, routing_key: str) -> None:
        if self.fail_unbind:
            raise RuntimeError("unbind failed")
        self.unbinds.append(routing_key)
        if routing_key in self.bindings:
            self.bindings.remove(routing_key)


class _FakeBroker:
    def __init__(self, queue: _FakeQueue, exchange: object) -> None:
        self.queue = queue
        self.exchange = exchange
        self.queue_declarations = 0
        self.exchange_declarations = 0

    async def declare_queue(self, queue: RabbitQueue) -> _FakeQueue:
        self.queue_declarations += 1
        return self.queue

    async def declare_exchange(self, exchange: RabbitExchange) -> object:
        self.exchange_declarations += 1
        return self.exchange


def _bindings(
    *,
    fail_bind: bool = False,
    fail_unbind: bool = False,
) -> tuple[RabbitDmUserEventBindings, _FakeQueue, _FakeBroker]:
    queue = _FakeQueue(fail_bind=fail_bind, fail_unbind=fail_unbind)
    broker = _FakeBroker(queue, object())
    bindings = RabbitDmUserEventBindings(
        broker,  # type: ignore[arg-type]
        RabbitExchange("messaging.events.test"),
        RabbitQueue("", exclusive=True, auto_delete=True),
    )
    return bindings, queue, broker


@pytest.mark.asyncio
async def test_start_declares_the_instance_queue_and_exchange_only_once() -> None:
    bindings, _, broker = _bindings()

    await bindings.start()
    await bindings.start()

    assert broker.queue_declarations == 1
    assert broker.exchange_declarations == 1


@pytest.mark.asyncio
async def test_acquire_binds_the_username_and_release_unbinds_on_the_last_connection() -> None:
    bindings, queue, _ = _bindings()
    await bindings.start()

    await bindings.acquire("Lucia")
    await bindings.acquire("lucia")

    assert queue.binds == [dm_user_routing_key("lucia")]
    assert queue.bindings == [dm_user_routing_key("lucia")]

    await bindings.release("lucia")
    assert queue.unbinds == []
    assert queue.bindings == [dm_user_routing_key("lucia")]

    await bindings.release("LUCIA")
    assert queue.unbinds == [dm_user_routing_key("lucia")]
    assert queue.bindings == []


@pytest.mark.asyncio
async def test_concurrent_connections_are_serialized() -> None:
    bindings, queue, _ = _bindings()
    await bindings.start()

    await asyncio.gather(*(bindings.acquire("lucia") for _ in range(5)))
    assert queue.binds == [dm_user_routing_key("lucia")]

    await asyncio.gather(*(bindings.release("lucia") for _ in range(5)))
    assert queue.unbinds == [dm_user_routing_key("lucia")]
    assert queue.bindings == []


@pytest.mark.asyncio
async def test_a_bind_failure_is_propagated_and_does_not_leave_state() -> None:
    bindings, queue, _ = _bindings(fail_bind=True)
    await bindings.start()

    with pytest.raises(DmBindingError):
        await bindings.acquire("lucia")

    queue.fail_bind = False
    await bindings.acquire("lucia")

    assert queue.binds == [dm_user_routing_key("lucia")]


@pytest.mark.asyncio
async def test_releasing_an_unknown_interest_is_a_noop() -> None:
    bindings, queue, _ = _bindings()
    await bindings.start()

    await bindings.release("lucia")

    assert queue.binds == []
    assert queue.unbinds == []


@pytest.mark.asyncio
async def test_using_the_manager_before_start_fails() -> None:
    bindings, _, _ = _bindings()

    with pytest.raises(RuntimeError):
        await bindings.acquire("lucia")
