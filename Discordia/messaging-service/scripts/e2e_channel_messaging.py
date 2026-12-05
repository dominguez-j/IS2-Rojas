"""Prueba end-to-end de mensajería a través del gateway (Entregas 1a, 1b y 2).

Verifica el envío en vivo, la idempotencia, los permisos, el historial REST, la reconexión por
`afterSeq` y la eliminación de mensajes (autor, moderación y rechazo). Requiere el stack levantado:
    docker compose -f docker-compose.local.yml up --build -d
Ejecutar desde messaging-service con:
    uv run python scripts/e2e_channel_messaging.py
"""

import asyncio
import json
import sys
from uuid import uuid4

import httpx
import websockets

GATEWAY = "http://localhost:8080"
WS_URL = "ws://localhost:8080/api/v1/ws"
PASSWORD = "TestPass123!"
MAX_HISTORY_LIMIT = 100

results = []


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


async def main() -> int:
    suffix = uuid4().hex[:8]
    owner = f"e2eowner{suffix}"[:22]
    member = f"e2emember{suffix}"[:22]
    outsider = f"e2eoutsider{suffix}"[:22]

    async with httpx.AsyncClient(timeout=15) as client:
        owner_token = await register_and_login(client, owner)
        member_token = await register_and_login(client, member)
        outsider_token = await register_and_login(client, outsider)
        owner_headers = {"Authorization": f"Bearer {owner_token}"}
        member_headers = {"Authorization": f"Bearer {member_token}"}
        outsider_headers = {"Authorization": f"Bearer {outsider_token}"}

        server = await client.post(
            f"{GATEWAY}/api/v1/servers/", headers=owner_headers, json={"name": "E2E WS"}
        )
        server_id = server.json()["serverId"]
        channel = await client.post(
            f"{GATEWAY}/api/v1/servers/channels",
            headers=owner_headers,
            json={"serverId": server_id, "name": "e2e-chat", "type": "TEXT"},
        )
        channel_id = channel.json()["channelId"]

        invitation = await client.post(
            f"{GATEWAY}/api/v1/servers/{server_id}/invitations", headers=owner_headers, json={}
        )
        invitation_token = invitation.json()["token"]
        join = await client.post(
            f"{GATEWAY}/api/v1/servers/invitations/{invitation_token}/join",
            headers=member_headers,
        )
        check("El segundo usuario se une por invitacion", join.status_code == 200)

    async with (
        websockets.connect(f"{WS_URL}?access_token={owner_token}") as owner_ws,
        websockets.connect(f"{WS_URL}?access_token={member_token}") as member_ws,
        websockets.connect(f"{WS_URL}?access_token={outsider_token}") as outsider_ws,
    ):
        check("Handshake owner", json.loads(await owner_ws.recv())["type"] == "ready")
        check("Handshake member", json.loads(await member_ws.recv())["type"] == "ready")
        check("Handshake outsider", json.loads(await outsider_ws.recv())["type"] == "ready")

        await owner_ws.send(json.dumps({"type": "subscribe", "channelId": channel_id}))
        check(
            "Owner se suscribe",
            json.loads(await owner_ws.recv())["type"] == "subscribed",
        )
        await member_ws.send(json.dumps({"type": "subscribe", "channelId": channel_id}))
        check(
            "Member se suscribe",
            json.loads(await member_ws.recv())["type"] == "subscribed",
        )

        # CA 3: un no miembro no puede suscribirse.
        await outsider_ws.send(json.dumps({"type": "subscribe", "channelId": channel_id}))
        outsider_error = json.loads(await outsider_ws.recv())
        check(
            "CA3: no miembro recibe forbidden",
            outsider_error.get("type") == "error" and outsider_error.get("code") == "forbidden",
            str(outsider_error),
        )

        # CA 1: el mensaje se entrega en tiempo real a los suscritos.
        nonce = str(uuid4())
        await owner_ws.send(
            json.dumps(
                {
                    "type": "message.send",
                    "channelId": channel_id,
                    "content": "hola en vivo",
                    "nonce": nonce,
                }
            )
        )
        owner_frames = [json.loads(await owner_ws.recv()), json.loads(await owner_ws.recv())]
        created = next(f for f in owner_frames if f["type"] == "message.created")
        ack = next(f for f in owner_frames if f["type"] == "ack")
        member_created = json.loads(await member_ws.recv())

        check(
            "CA1: el emisor recibe ack",
            ack["nonce"] == nonce and ack["seq"] == created["message"]["seq"],
        )
        check(
            "CA1: el otro miembro recibe el mensaje en vivo",
            member_created["type"] == "message.created"
            and member_created["message"]["content"] == "hola en vivo"
            and member_created["message"]["author"] == owner,
            str(member_created),
        )

        # Idempotencia: reintentar el mismo nonce no crea otro mensaje.
        await owner_ws.send(
            json.dumps(
                {
                    "type": "message.send",
                    "channelId": channel_id,
                    "content": "hola en vivo",
                    "nonce": nonce,
                }
            )
        )
        retry_ack = json.loads(await asyncio.wait_for(owner_ws.recv(), timeout=5))
        check(
            "Idempotencia: el reintento devuelve el mismo mensaje sin re-difundir",
            retry_ack["type"] == "ack"
            and retry_ack["messageId"] == ack["messageId"]
            and retry_ack["seq"] == ack["seq"],
            str(retry_ack),
        )

        # CA 2: mensaje vacío.
        await owner_ws.send(
            json.dumps(
                {
                    "type": "message.send",
                    "channelId": channel_id,
                    "content": "   ",
                    "nonce": str(uuid4()),
                }
            )
        )
        empty_error = json.loads(await owner_ws.recv())
        check(
            "CA2: mensaje vacio rechazado",
            empty_error.get("code") == "invalid_payload",
            str(empty_error),
        )

        # CA 4: mensaje demasiado largo.
        await owner_ws.send(
            json.dumps(
                {
                    "type": "message.send",
                    "channelId": channel_id,
                    "content": "x" * 2001,
                    "nonce": str(uuid4()),
                }
            )
        )
        long_error = json.loads(await owner_ws.recv())
        check(
            "CA4: mensaje demasiado largo rechazado",
            long_error.get("code") == "invalid_payload",
            str(long_error),
        )

        # Ping/pong.
        await owner_ws.send(json.dumps({"type": "ping"}))
        check("Ping responde pong", json.loads(await owner_ws.recv())["type"] == "pong")

        # Segundo mensaje (del member) para tener historial con dos autores.
        first_seq = created["message"]["seq"]
        await member_ws.send(
            json.dumps(
                {
                    "type": "message.send",
                    "channelId": channel_id,
                    "content": "segundo mensaje",
                    "nonce": str(uuid4()),
                }
            )
        )
        member_frames = [json.loads(await member_ws.recv()), json.loads(await member_ws.recv())]
        member_created = next(f for f in member_frames if f["type"] == "message.created")
        second_seq = member_created["message"]["seq"]
        second_message_id = member_created["message"]["id"]
        owner_created = json.loads(await owner_ws.recv())
        check(
            "El segundo mensaje tambien se entrega en vivo",
            owner_created["message"]["seq"] == second_seq
            and owner_created["message"]["author"] == member,
            str(owner_created),
        )

        # Historial REST a través del gateway.
        history_url = f"{GATEWAY}/api/v1/channels/{channel_id}/messages"
        async with httpx.AsyncClient(timeout=15) as client:
            response = await client.get(history_url, headers=member_headers)
            body = response.json()
            sequences = [item["seq"] for item in body["items"]]
            contents = [item["content"] for item in body["items"]]
            check(
                "Historial: 200, orden cronologico y ambos mensajes",
                response.status_code == 200
                and sequences == sorted(sequences)
                and contents == ["hola en vivo", "segundo mensaje"],
                str(body),
            )
            check(
                "Historial: cursores de la pagina",
                body["nextBefore"] == first_seq and body["nextAfter"] == second_seq,
                str(body),
            )

            page = await client.get(
                history_url,
                params={"before": second_seq, "limit": 1},
                headers=member_headers,
            )
            check(
                "Historial: before pagina hacia atras",
                page.status_code == 200
                and [item["seq"] for item in page.json()["items"]] == [first_seq],
                page.text,
            )

            invalid_limit = await client.get(
                history_url,
                params={"limit": MAX_HISTORY_LIMIT + 1},
                headers=member_headers,
            )
            check(
                "Historial: limit fuera de rango -> 422",
                invalid_limit.status_code == 422
                and invalid_limit.headers["content-type"].startswith("application/problem+json"),
                f"{invalid_limit.status_code} {invalid_limit.text}",
            )

            mixed_cursors = await client.get(
                history_url,
                params={"before": second_seq, "after": first_seq},
                headers=member_headers,
            )
            check("Historial: before+after -> 422", mixed_cursors.status_code == 422)

            anonymous = await client.get(history_url)
            check("Historial: sin token -> 401", anonymous.status_code == 401)

            outsider = await client.get(history_url, headers=outsider_headers)
            check("Historial: no miembro -> 403", outsider.status_code == 403)

        # Reconexión: el cliente pide el delta desde el primer seq.
        await owner_ws.send(
            json.dumps(
                {
                    "type": "subscribe",
                    "channelId": channel_id,
                    "afterSeq": first_seq,
                }
            )
        )
        subscribed = json.loads(await owner_ws.recv())
        delta = json.loads(await owner_ws.recv())
        check(
            "Reconexion: subscribed con resynced=true",
            subscribed.get("type") == "subscribed" and subscribed.get("resynced") is True,
            str(subscribed),
        )
        check(
            "Reconexion: se reenvia el delta perdido",
            delta.get("type") == "message.created" and delta["message"]["seq"] == second_seq,
            str(delta),
        )

        # Eliminar CA1: el autor borra su propio mensaje y los suscritos reciben el tombstone.
        await member_ws.send(
            json.dumps(
                {
                    "type": "message.delete",
                    "messageId": second_message_id,
                    "nonce": str(uuid4()),
                }
            )
        )
        member_frames = [json.loads(await member_ws.recv()), json.loads(await member_ws.recv())]
        member_ack = next(f for f in member_frames if f["type"] == "ack")
        member_tombstone = next(f for f in member_frames if f["type"] == "message.deleted")
        owner_tombstone = json.loads(await owner_ws.recv())
        check(
            "Eliminar CA1: el autor recibe ack",
            member_ack["messageId"] == second_message_id,
            str(member_ack),
        )
        check(
            "Eliminar CA1: el otro miembro recibe el tombstone",
            owner_tombstone["type"] == "message.deleted"
            and owner_tombstone["messageId"] == second_message_id
            and member_tombstone == owner_tombstone,
            str(owner_tombstone),
        )

        # Eliminar CA3: sin autoría ni permisos, el ajeno se rechaza.
        await member_ws.send(
            json.dumps(
                {
                    "type": "message.delete",
                    "messageId": created["message"]["id"],
                    "nonce": str(uuid4()),
                }
            )
        )
        forbidden = json.loads(await member_ws.recv())
        check(
            "Eliminar CA3: sin permiso -> forbidden",
            forbidden.get("type") == "error" and forbidden.get("code") == "forbidden",
            str(forbidden),
        )

        # Eliminar: un mensaje inexistente devuelve not_found.
        await owner_ws.send(
            json.dumps(
                {
                    "type": "message.delete",
                    "messageId": str(uuid4()),
                    "nonce": str(uuid4()),
                }
            )
        )
        not_found = json.loads(await owner_ws.recv())
        check(
            "Eliminar: mensaje inexistente -> not_found",
            not_found.get("type") == "error" and not_found.get("code") == "not_found",
            str(not_found),
        )

        # Eliminar CA2: con `manage_messages`, el moderador borra el mensaje ajeno.
        async with httpx.AsyncClient(timeout=15) as client:
            role = await client.post(
                f"{GATEWAY}/api/v1/servers/{server_id}/roles",
                headers=owner_headers,
                json={
                    "name": f"mods-{suffix}",
                    "color": "#FF0000",
                    "permissions": ["manage_messages"],
                },
            )
            check(
                "Eliminar CA2: se crea el rol con manage_messages",
                role.status_code in (200, 201),
                f"{role.status_code} {role.text}",
            )
            role_id = role.json()["roleId"]
            assigned = await client.post(
                f"{GATEWAY}/api/v1/servers/{server_id}/members/{member}/roles/{role_id}",
                headers=owner_headers,
            )
            check(
                "Eliminar CA2: el rol se asigna al miembro",
                assigned.status_code in (200, 201),
                f"{assigned.status_code} {assigned.text}",
            )

            await member_ws.send(
                json.dumps(
                    {
                        "type": "message.delete",
                        "messageId": created["message"]["id"],
                        "nonce": str(uuid4()),
                    }
                )
            )
            member_frames = [
                json.loads(await member_ws.recv()),
                json.loads(await member_ws.recv()),
            ]
            moderator_ack = next(f for f in member_frames if f["type"] == "ack")
            owner_tombstone = json.loads(await owner_ws.recv())
            check(
                "Eliminar CA2: el moderador borra el mensaje ajeno",
                moderator_ack["messageId"] == created["message"]["id"],
                str(moderator_ack),
            )
            check(
                "Eliminar CA2: el autor recibe el tombstone",
                owner_tombstone["type"] == "message.deleted"
                and owner_tombstone["messageId"] == created["message"]["id"],
                str(owner_tombstone),
            )

            final_history = await client.get(history_url, headers=member_headers)
            check(
                "Eliminar: el historial ya no muestra los mensajes borrados",
                final_history.status_code == 200 and final_history.json()["items"] == [],
                final_history.text,
            )

    failed = [name for name, ok in results if not ok]
    print()
    print(f"{len(results) - len(failed)}/{len(results)} verificaciones OK")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
