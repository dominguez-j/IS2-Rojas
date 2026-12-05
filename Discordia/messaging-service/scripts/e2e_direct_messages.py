"""Prueba end-to-end de mensajes directos a través del gateway.

Requiere el stack completo levantado:
    docker compose -f docker-compose.local.yml up --build -d
Ejecutar desde messaging-service con:
    uv run python scripts/e2e_direct_messages.py

También requiere que User Service exponga GET /internal/users/{username}/exists y que el
gateway enrute /api/v1/conversations/** hacia Messaging.
"""

import asyncio
import json
from uuid import uuid4

import httpx
import websockets

GATEWAY = "http://localhost:8080"
WS_URL = "ws://localhost:8080/api/v1/ws"
PASSWORD = "TestPass123!"

results: list[tuple[str, bool]] = []


def check(name: str, condition: bool, detail: str = "") -> None:
    results.append((name, condition))
    mark = "PASS" if condition else "FAIL"
    print(f"[{mark}] {name}" + (f" -> {detail}" if detail and not condition else ""))


async def register_and_login(client: httpx.AsyncClient, username: str) -> str:
    await client.post(
        f"{GATEWAY}/api/v1/users/",
        json={"username": username, "email": f"{username}@example.com", "password": PASSWORD},
    )
    response = await client.post(
        f"{GATEWAY}/api/v1/auth/login",
        json={"identifier": username, "password": PASSWORD},
    )
    response.raise_for_status()
    return response.json()["accessToken"]


async def receive_until(socket, expected_type: str, *, timeout: float = 5) -> dict:
    for _ in range(10):
        frame = json.loads(await asyncio.wait_for(socket.recv(), timeout=timeout))
        if frame.get("type") == expected_type:
            return frame
    raise AssertionError(f"No llegó el frame {expected_type}")


async def receive_pair(
    socket,
    first_type: str,
    *,
    timeout: float = 5,
) -> tuple[dict, dict]:
    """El ack y el evento pueden llegar en cualquier orden."""
    received: dict[str, dict] = {}
    for _ in range(10):
        frame = json.loads(await asyncio.wait_for(socket.recv(), timeout=timeout))
        frame_type = frame.get("type")
        if frame_type in {first_type, "ack"}:
            received[frame_type] = frame
        if first_type in received and "ack" in received:
            return received[first_type], received["ack"]
    raise AssertionError(f"No llegaron {first_type} y ack")


async def send_dm(socket, recipient: str, content: str) -> tuple[dict, dict]:
    nonce = str(uuid4())
    await socket.send(
        json.dumps(
            {
                "type": "dm.send",
                "recipientUsername": recipient,
                "content": content,
                "nonce": nonce,
            }
        )
    )
    return await receive_pair(socket, "message.created")


async def edit_dm(socket, message_id: str, content: str) -> tuple[dict, dict]:
    nonce = str(uuid4())
    await socket.send(
        json.dumps(
            {
                "type": "dm.edit",
                "messageId": message_id,
                "content": content,
                "nonce": nonce,
            }
        )
    )
    return await receive_pair(socket, "message.updated")


async def delete_dm(socket, message_id: str) -> tuple[dict, dict]:
    nonce = str(uuid4())
    await socket.send(
        json.dumps(
            {
                "type": "dm.delete",
                "messageId": message_id,
                "nonce": nonce,
            }
        )
    )
    return await receive_pair(socket, "message.deleted")


async def main() -> int:
    suffix = uuid4().hex[:8]
    ana = f"e2eana{suffix}"[:22]
    juan = f"e2ejuan{suffix}"[:22]

    async with httpx.AsyncClient(timeout=15) as client:
        ana_token = await register_and_login(client, ana)
        juan_token = await register_and_login(client, juan)
        juan_headers = {"Authorization": f"Bearer {juan_token}"}

        async with (
            websockets.connect(f"{WS_URL}?access_token={ana_token}") as ana_ws,
            websockets.connect(f"{WS_URL}?access_token={juan_token}") as juan_ws,
        ):
            check("Handshake Ana", json.loads(await ana_ws.recv())["type"] == "ready")
            check("Handshake Juan", json.loads(await juan_ws.recv())["type"] == "ready")

            created, ack = await send_dm(ana_ws, juan, "hola juan")
            juan_created = await receive_until(juan_ws, "message.created")

            check(
                "CA2: el primer mensaje crea la conversación",
                bool(created["message"].get("conversationId"))
                and ack.get("conversationId") == created["message"]["conversationId"],
            )
            check(
                "CA1: el destinatario conectado recibe el DM en vivo",
                juan_created["message"]["conversationId"] == created["message"]["conversationId"]
                and juan_created["message"]["content"] == "hola juan",
                str(juan_created),
            )

            conversation_id = created["message"]["conversationId"]
            listed = await client.get(f"{GATEWAY}/api/v1/conversations", headers=juan_headers)
            check(
                "CA2: la conversación queda disponible para ambos",
                listed.status_code == 200
                and any(
                    item["id"] == conversation_id and item["participantUsername"] == ana
                    for item in listed.json()["items"]
                ),
                listed.text,
            )

            message_id = created["message"]["id"]
            edited, edit_ack = await edit_dm(ana_ws, message_id, "hola juan, editado")
            juan_updated = await receive_until(juan_ws, "message.updated")
            check(
                "Editar DM: ambos participantes reciben la edición",
                edited["message"]["content"] == "hola juan, editado"
                and edited["message"]["editedAt"] is not None
                and juan_updated["message"]["content"] == "hola juan, editado"
                and edit_ack["conversationId"] == conversation_id,
                str(edited),
            )

            deleted, delete_ack = await delete_dm(ana_ws, message_id)
            juan_deleted = await receive_until(juan_ws, "message.deleted")
            check(
                "Eliminar DM: ambos participantes reciben el tombstone",
                deleted["messageId"] == message_id
                and deleted.get("conversationId") == conversation_id
                and juan_deleted["messageId"] == message_id
                and delete_ack["conversationId"] == conversation_id,
                str(deleted),
            )

        # Juan está desconectado: el mensaje queda pendiente en el historial.
        async with websockets.connect(f"{WS_URL}?access_token={ana_token}") as ana_ws:
            json.loads(await ana_ws.recv())
            _, ack_offline = await send_dm(ana_ws, juan, "mensaje offline")

        history = await client.get(
            f"{GATEWAY}/api/v1/conversations/{conversation_id}/messages",
            headers=juan_headers,
        )
        check(
            "CA1: el mensaje a un usuario desconectado queda pendiente",
            history.status_code == 200
            and any(
                item["content"] == "mensaje offline" and item["seq"] == ack_offline["seq"]
                for item in history.json()["items"]
            ),
            history.text,
        )

        read = await client.put(
            f"{GATEWAY}/api/v1/conversations/{conversation_id}/read-state",
            json={"lastReadSeq": ack_offline["seq"]},
            headers=juan_headers,
        )
        check("Lectura: Juan marca la conversación como leída", read.status_code == 204, read.text)

        listed_after_read = await client.get(
            f"{GATEWAY}/api/v1/conversations",
            headers=juan_headers,
        )
        conversation = next(
            item for item in listed_after_read.json()["items"] if item["id"] == conversation_id
        )
        check(
            "No leídos: la conversación queda al día",
            conversation["unreadCount"] == 0 and conversation["hasUnread"] is False,
            str(conversation),
        )

    failed = [name for name, passed in results if not passed]
    print(f"\n{len(results) - len(failed)}/{len(results)} checks OK")
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(asyncio.run(main()))
