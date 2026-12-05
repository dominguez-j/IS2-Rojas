import {readFileSync} from 'node:fs';
import {join} from 'node:path';
import {runInNewContext} from 'node:vm';
import {ModuleKind, transpileModule} from 'typescript';

type Config = typeof import('../src');

// Jest's Expo preset inlines the flags, so read the config with a fresh
// environment for each case.
const source = readFileSync(join(__dirname, '../src/index.ts'), 'utf8');
const {outputText} = transpileModule(source, {
  compilerOptions: {module: ModuleKind.CommonJS},
});

function readConfig(env: NodeJS.ProcessEnv): Config {
  const exports: Partial<Config> = {};
  runInNewContext(outputText, {exports, process: {env}});
  return exports as Config;
}

const flowFlags: readonly [string, (config: Config) => boolean][] = [
  [
    'EXPO_PUBLIC_ACCOUNT_SWITCHER_ENABLED',
    config => config.isDeviceAccountSwitcherEnabled(),
  ],
  ['EXPO_PUBLIC_ACCOUNT_PUSH_ENABLED', config => config.isAccountPushEnabled()],
  ['EXPO_PUBLIC_PUSH_MUTES_ENABLED', config => config.isPushMutesEnabled()],
  ['EXPO_PUBLIC_ANDROID_PUSH_ENABLED', config => config.isAndroidPushEnabled()],
  ['EXPO_PUBLIC_WEB_PUSH_ENABLED', config => config.getWebPushConfig().enabled],
];

it.each(flowFlags)(
  '%s habilita el flujo por defecto y respeta false',
  (flag, enabled) => {
    expect(enabled(readConfig({}))).toBe(true);
    expect(enabled(readConfig({[flag]: 'false'}))).toBe(false);
    expect(enabled(readConfig({[flag]: 'true'}))).toBe(true);
  },
);

it('solo activa el simulador si se pide en desarrollo', () => {
  const flag = 'EXPO_PUBLIC_ACCOUNT_PUSH_SIMULATION_ENABLED';
  expect(readConfig({}).isAccountPushSimulationEnabled()).toBe(false);
  expect(readConfig({[flag]: 'true'}).isAccountPushSimulationEnabled()).toBe(
    true,
  );
  expect(
    readConfig({
      EXPO_PUBLIC_ENVIRONMENT: 'production',
      [flag]: 'true',
    }).isAccountPushSimulationEnabled(),
  ).toBe(false);
});
