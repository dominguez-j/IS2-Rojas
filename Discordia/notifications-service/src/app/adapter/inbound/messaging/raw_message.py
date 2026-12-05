from faststream.rabbit import RabbitMessage


async def decode_raw(message: RabbitMessage) -> bytes:
    """Leave JSON decoding to the adapter so invalid contracts can be acknowledged."""
    return message.body
