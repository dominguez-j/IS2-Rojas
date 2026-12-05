"""Genera mensajes intercalados entre dos cuentas para probar búsqueda e historial.

Por defecto usa la cuenta OAuth ``g2.discordia`` y crea una cuenta peer temporal.
Como las cuentas OAuth no tienen contraseña, el token de ``g2.discordia`` se firma
con el secreto JWT local del stack de Docker Compose. Si ya tenés un access token
real, pasalo con ``--oauth-token``.

Uso típico (stack local levantado):
    cd messaging-service
    uv run python scripts/seed_channel_messages.py

Crea un servidor y un canal nuevos, manda 100 mensajes alternados y muestra los
IDs y el término de búsqueda para probar en la app:

    uv run python scripts/seed_channel_messages.py --count 100

Para probar un canal existente (ambas cuentas ya deben ser miembros):
    uv run python scripts/seed_channel_messages.py --channel-id <uuid>
"""

from __future__ import annotations

import argparse
import asyncio
import json
import os
from collections.abc import Callable
from datetime import UTC, datetime, timedelta
from uuid import UUID, uuid4

import httpx
import websockets
from jose import jwt

DEFAULT_GATEWAY = "http://localhost:8080"
DEFAULT_FRONTEND = "http://localhost:8081"
DEFAULT_JWT_SECRET = "local-discordia-shared-jwt-secret-32b"
DEFAULT_JWT_ISSUER = "https://gateway.discordia.local"
DEFAULT_PASSWORD = "TestPass123!"


def sign_access_token(
    username: str,
    *,
    secret: str,
    issuer: str,
    ttl_minutes: int = 60,
) -> str:
    now = datetime.now(UTC)
    return jwt.encode(
        {
            "sub": username,
            "username": username,
            "roles": ["USER"],
            "iss": issuer,
            "iat": now,
            "exp": now + timedelta(minutes=ttl_minutes),
            "jti": str(uuid4()),
            "sid": str(uuid4()),
        },
        secret,
        algorithm="HS256",
    )


async def register_and_login(
    client: httpx.AsyncClient,
    gateway: str,
    username: str,
    password: str,
) -> str:
    # Si la cuenta ya existe (por ejemplo, una corrida anterior), el registro
    # puede fallar; el login de abajo es la verificación real.
    await client.post(
        f"{gateway}/api/v1/users/",
        json={
            "username": username,
            "email": f"{username}@example.com",
            "password": password,
        },
    )
    response = await client.post(
        f"{gateway}/api/v1/auth/login",
        json={"identifier": username, "password": password},
    )
    response.raise_for_status()
    return response.json()["accessToken"]


async def receive_until(
    socket,
    predicate: Callable[[dict], bool],
    *,
    timeout: float = 10,
) -> dict:
    for _ in range(50):
        frame = json.loads(await asyncio.wait_for(socket.recv(), timeout=timeout))
        if frame.get("type") == "error":
            raise RuntimeError(f"El servidor rechazó el frame: {frame}")
        if predicate(frame):
            return frame
    raise RuntimeError("No llegó el frame esperado")


async def create_server_and_channel(
    client: httpx.AsyncClient,
    gateway: str,
    oauth_token: str,
    peer_token: str,
    *,
    server_name: str,
    channel_name: str,
) -> tuple[UUID, UUID]:
    oauth_headers = {"Authorization": f"Bearer {oauth_token}"}
    peer_headers = {"Authorization": f"Bearer {peer_token}"}

    server_response = await client.post(
        f"{gateway}/api/v1/servers/",
        headers=oauth_headers,
        json={"name": server_name},
    )
    server_response.raise_for_status()
    server_id = UUID(server_response.json()["serverId"])

    channel_response = await client.post(
        f"{gateway}/api/v1/servers/channels",
        headers=oauth_headers,
        json={"serverId": str(server_id), "name": channel_name, "type": "TEXT"},
    )
    channel_response.raise_for_status()
    channel_id = UUID(channel_response.json()["channelId"])

    invitation_response = await client.post(
        f"{gateway}/api/v1/servers/{server_id}/invitations",
        headers=oauth_headers,
        json={},
    )
    invitation_response.raise_for_status()
    invitation_token = invitation_response.json()["token"]

    join_response = await client.post(
        f"{gateway}/api/v1/servers/invitations/{invitation_token}/join",
        headers=peer_headers,
    )
    join_response.raise_for_status()
    return server_id, channel_id


async def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--gateway", default=os.getenv("GATEWAY", DEFAULT_GATEWAY))
    parser.add_argument("--frontend-url", default=os.getenv("FRONTEND_URL", DEFAULT_FRONTEND))
    parser.add_argument(
        "--oauth-username",
        default=os.getenv("OAUTH_USERNAME", "g2.discordia"),
    )
    parser.add_argument(
        "--oauth-token",
        default=os.getenv("OAUTH_ACCESS_TOKEN"),
        help="Access token de la cuenta OAuth; si falta se firma uno local.",
    )
    parser.add_argument(
        "--peer-username",
        default=os.getenv("PEER_USERNAME") or f"seedpeer{uuid4().hex[:6]}",
    )
    parser.add_argument("--peer-password", default=os.getenv("PEER_PASSWORD", DEFAULT_PASSWORD))
    parser.add_argument("--count", type=int, default=100)
    parser.add_argument(
        "--delay",
        type=float,
        default=0.05,
        help="Segundos entre mensajes para que los timestamps sean distintos.",
    )
    parser.add_argument(
        "--channel-id",
        default=os.getenv("CHANNEL_ID"),
        help="Canal existente; si se indica no se crea servidor/canal.",
    )
    parser.add_argument(
        "--jwt-secret", default=os.getenv("DISCORDIA_JWT_SECRET", DEFAULT_JWT_SECRET)
    )
    parser.add_argument("--jwt-issuer", default=os.getenv("JWT_ISSUER", DEFAULT_JWT_ISSUER))
    args = parser.parse_args()

    if args.count < 1:
        parser.error("--count debe ser mayor que 0")

    suite = uuid4().hex[:8]
    marker = f"seed-{suite}"
    oauth_username = args.oauth_username.strip().lower()
    peer_username = args.peer_username.strip().lower()

    oauth_token = args.oauth_token or sign_access_token(
        oauth_username,
        secret=args.jwt_secret,
        issuer=args.jwt_issuer,
    )

    async with httpx.AsyncClient(timeout=20) as client:
        peer_token = await register_and_login(
            client, args.gateway, peer_username, args.peer_password
        )

        server_id: UUID | None = None
        if args.channel_id:
            channel_id = UUID(args.channel_id)
        else:
            server_id, channel_id = await create_server_and_channel(
                client,
                args.gateway,
                oauth_token,
                peer_token,
                server_name=f"Seed búsqueda {suite}",
                channel_name=f"seed-{suite}",
            )

    ws_base = args.gateway.replace("http://", "ws://").replace("https://", "wss://")
    ws_url = f"{ws_base.rstrip('/')}/api/v1/ws"

    async with (
        websockets.connect(f"{ws_url}?access_token={oauth_token}") as oauth_ws,
        websockets.connect(f"{ws_url}?access_token={peer_token}") as peer_ws,
    ):
        await receive_until(oauth_ws, lambda frame: frame.get("type") == "ready")
        await receive_until(peer_ws, lambda frame: frame.get("type") == "ready")

        subscribe = json.dumps({"type": "subscribe", "channelId": str(channel_id)})
        await oauth_ws.send(subscribe)
        await peer_ws.send(subscribe)
        await receive_until(oauth_ws, lambda frame: frame.get("type") == "subscribed")
        await receive_until(peer_ws, lambda frame: frame.get("type") == "subscribed")

        sockets = {oauth_username: oauth_ws, peer_username: peer_ws}
        sent: list[dict[str, object]] = []

        for index in range(args.count):
            author = oauth_username if index % 2 == 0 else peer_username
            content = f"{marker} mensaje {index + 1:03d} de {author}"
            nonce = str(uuid4())
            sender = sockets[author]
            receiver = peer_ws if author == oauth_username else oauth_ws

            await sender.send(
                json.dumps(
                    {
                        "type": "message.send",
                        "channelId": str(channel_id),
                        "content": content,
                        "nonce": nonce,
                    }
                )
            )
            ack = await receive_until(
                sender,
                lambda frame, expected_nonce=nonce: (
                    frame.get("type") == "ack" and frame.get("nonce") == expected_nonce
                ),
            )
            await receive_until(
                receiver,
                lambda frame, expected_content=content, expected_author=author: (
                    frame.get("type") == "message.created"
                    and frame.get("message", {}).get("content") == expected_content
                    and frame.get("message", {}).get("author") == expected_author
                ),
            )
            sent.append({"seq": ack["seq"], "author": author, "content": content})

            if args.delay > 0 and index + 1 < args.count:
                await asyncio.sleep(args.delay)

            if (index + 1) % 10 == 0 or index + 1 == args.count:
                print(
                    f"Enviados {index + 1}/{args.count} (último seq {ack['seq']}, autor {author})"
                )

    print("\nListo.")
    if server_id is not None:
        print(f"serverId: {server_id}")
        print(f"App: {args.frontend_url.rstrip('/')}/home?selectServerId={server_id}")
    print(f"channelId: {channel_id}")
    print(f"Término de búsqueda: {marker}")
    print(f"Mensajes enviados: {len(sent)}")
    print(
        f"Autores alternados: {sent[0]['author']} / {sent[1]['author'] if len(sent) > 1 else '-'}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(asyncio.run(main()))
