import {ApiError} from '@discordia/api-client';
import {
  needsInstallationRenewal,
  registerInstallation,
} from '../data/registerInstallation';

const expiresAt = '2099-01-01T00:00:00Z';
const lease = {etag: '"new"', active: true, paused: true, expiresAt};

function dependencies(
  record = null as {id: string; etag?: string; expiresAt?: string} | null,
) {
  return {
    read: jest.fn(async () => record),
    write: jest.fn(async () => {}),
    newId: jest.fn(() => 'installation'),
    get: jest.fn().mockResolvedValue(lease),
    put: jest.fn().mockResolvedValue('"new"'),
  };
}

test('persists a stable ID before first PUT and saves the expiry confirmed by NS', async () => {
  const deps = dependencies();
  const signal = new AbortController().signal;
  await registerInstallation(deps, 'push', signal);
  expect(deps.write).toHaveBeenNthCalledWith(1, {id: 'installation'});
  expect(deps.put).toHaveBeenCalledWith(
    'installation',
    'push',
    undefined,
    signal,
  );
  expect(deps.write).toHaveBeenLastCalledWith({
    id: 'installation',
    etag: '"new"',
    expiresAt,
  });
});

test('recovers a concurrent pause by using its new ETag on the same installation', async () => {
  const deps = dependencies({id: 'installation', etag: '"old"'});
  deps.put.mockRejectedValueOnce(new ApiError(412, null));
  const signal = new AbortController().signal;
  await registerInstallation(deps, 'push', signal);
  expect(deps.put.mock.calls).toEqual([
    ['installation', 'push', '"old"', signal],
    ['installation', 'push', '"new"', signal],
  ]);
  expect(deps.newId).not.toHaveBeenCalled();
});

test('does not create a fresh ID to bypass a conflict after recovering the current version', async () => {
  const deps = dependencies({id: 'installation', etag: '"old"'});
  const conflict = new ApiError(412, null);
  deps.put.mockRejectedValue(conflict);
  await expect(
    registerInstallation(deps, 'push', new AbortController().signal),
  ).rejects.toBe(conflict);
  expect(deps.put).toHaveBeenCalledTimes(2);
  expect(deps.newId).not.toHaveBeenCalled();
  expect(deps.write).not.toHaveBeenCalled();
});

test('does not access NS after session cleanup or before the renewal window', async () => {
  const deps = dependencies({id: 'installation', etag: '"old"', expiresAt});
  const abort = new AbortController();
  await registerInstallation(deps, 'push', abort.signal);
  abort.abort();
  await registerInstallation(deps, 'push', abort.signal, true);
  expect(deps.get).not.toHaveBeenCalled();
  expect(deps.put).not.toHaveBeenCalled();
});

test('renews exactly at one day or when expired', () => {
  const now = Date.parse('2098-12-31T00:00:00Z');
  expect(needsInstallationRenewal(expiresAt, now - 1)).toBe(false);
  expect(needsInstallationRenewal(expiresAt, now)).toBe(true);
  expect(
    needsInstallationRenewal(expiresAt, Date.parse('2099-01-02T00:00:00Z')),
  ).toBe(true);
});
