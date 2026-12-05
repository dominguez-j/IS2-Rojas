import {spawn, type ChildProcessWithoutNullStreams} from 'node:child_process';
import {createServer, type Server} from 'node:http';
import {connect, type Socket} from 'node:net';
import {resolve} from 'node:path';
import type {Duplex} from 'node:stream';

function listen(server: Server): Promise<number> {
  return new Promise((resolvePort, reject) => {
    server.once('error', reject);
    server.listen(0, '127.0.0.1', () => {
      server.off('error', reject);
      resolvePort((server.address() as {port: number}).port);
    });
  });
}

it('conserva el handshake y puentea datos en ambos sentidos sin reenviar Origin', async () => {
  let upstreamOrigin: string | undefined;
  let upstreamPath: string | undefined;
  let gatewaySocket: Duplex | undefined;
  const gateway = createServer();
  gateway.on('upgrade', (request, socket) => {
    gatewaySocket = socket;
    upstreamOrigin = request.headers.origin;
    upstreamPath = request.url;
    socket.write(
      'HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n\r\n',
    );
    socket.on('data', data => socket.write(`echo:${data.toString()}`));
  });
  const gatewayPort = await listen(gateway);
  const reservation = createServer();
  const proxyPort = await listen(reservation);
  await new Promise<void>(resolveClose =>
    reservation.close(() => resolveClose()),
  );

  const proxy: ChildProcessWithoutNullStreams = spawn(
    process.execPath,
    [resolve(process.cwd(), 'scripts/dev-cors-proxy.mjs')],
    {
      env: {
        ...process.env,
        PROXY_TARGET: `http://127.0.0.1:${gatewayPort}`,
        PROXY_PORT: String(proxyPort),
      },
    },
  );
  let client: Socket | undefined;
  try {
    await new Promise<void>((ready, reject) => {
      const timeout = setTimeout(
        () => reject(new Error('El proxy no inició')),
        5000,
      );
      proxy.stdout.once('data', () => {
        clearTimeout(timeout);
        ready();
      });
      proxy.once('error', error => {
        clearTimeout(timeout);
        reject(error);
      });
      proxy.once('exit', code => {
        clearTimeout(timeout);
        reject(new Error(`El proxy terminó: ${code}`));
      });
    });

    const response = await new Promise<string>((resolveResponse, reject) => {
      client = connect(proxyPort, '127.0.0.1');
      let received = '';
      const timeout = setTimeout(
        () => reject(new Error('El túnel WebSocket no respondió')),
        5000,
      );
      client.on('connect', () =>
        client?.write(
          'GET /api/v1/ws?token=example HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nOrigin: http://localhost:8081\r\n\r\n',
        ),
      );
      client.on('data', data => {
        received += data.toString();
        if (
          received.includes('101 Switching Protocols') &&
          !received.includes('echo:PING')
        )
          client?.write('PING');
        if (received.includes('echo:PING')) {
          clearTimeout(timeout);
          resolveResponse(received);
        }
      });
      client.once('error', error => {
        clearTimeout(timeout);
        reject(error);
      });
    });

    expect(response).toContain('101 Switching Protocols');
    expect(response).toContain('echo:PING');
    expect(upstreamPath).toBe('/api/v1/ws?token=example');
    expect(upstreamOrigin).toBeUndefined();
  } finally {
    client?.destroy();
    gatewaySocket?.destroy();
    proxy.kill();
    await new Promise<void>(resolveClose =>
      gateway.close(() => resolveClose()),
    );
  }
}, 15000);
