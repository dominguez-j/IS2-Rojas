import {z} from 'zod';

import {FrameHandlerRegistry} from '../application/FrameHandlerRegistry';
import {RealtimeCommandFactory} from '../application/RealtimeCommandFactory';
import type {
  FrameCommandHandler,
  RealtimeCommand,
} from '../model/RealtimeCommand';

const command: RealtimeCommand = {
  key: 'test:a',
  scheduling: 'coalesce',
  execute: async () => ({status: 'success'}),
};
const schema = z.object({
  type: z.literal('test.refresh'),
  resource: z.string().min(1),
});
const handler: FrameCommandHandler = {
  createCommand: input => (schema.safeParse(input).success ? command : null),
};

it('resuelve por origen y tipo, valida con el handler y devuelve un comando sin ejecutarlo', () => {
  const execute = jest.spyOn(command, 'execute');
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([
      {origin: 'socket', type: 'test.refresh', handler},
    ]),
  );
  expect(
    factory.create({
      origin: 'socket',
      payload: {type: 'test.refresh', resource: 'a'},
    }),
  ).toBe(command);
  expect(execute).not.toHaveBeenCalled();
  execute.mockRestore();
});

it.each([
  null,
  [],
  1,
  'text',
  {},
  {type: 2},
  {type: 'unknown'},
  {type: 'test.refresh'},
])('descarta entradas no soportadas o inválidas: %p', payload => {
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([
      {origin: 'socket', type: 'test.refresh', handler},
    ]),
  );
  expect(factory.create({origin: 'socket', payload})).toBeNull();
});

it('un frame no elige su origen interno y los fallos de un handler se descartan', () => {
  const factory = new RealtimeCommandFactory(
    new FrameHandlerRegistry([
      {origin: 'timer', type: 'test.refresh', handler},
      {
        origin: 'socket',
        type: 'test.failure',
        handler: {
          createCommand: () => {
            throw new Error('bad');
          },
        },
      },
    ]),
  );
  const payload = {type: 'test.refresh', resource: 'a', origin: 'timer'};
  expect(factory.create({origin: 'socket', payload})).toBeNull();
  expect(factory.create({origin: 'timer', payload})).toBe(command);
  expect(
    factory.create({origin: 'socket', payload: {type: 'test.failure'}}),
  ).toBeNull();
});

it('rechaza registros duplicados y permite el mismo tipo para distintos orígenes', () => {
  const registration = {
    origin: 'socket' as const,
    type: 'test.refresh',
    handler,
  };
  expect(
    () => new FrameHandlerRegistry([registration, registration]),
  ).toThrow();
  expect(
    () =>
      new FrameHandlerRegistry([
        registration,
        {...registration, origin: 'timer'},
      ]),
  ).not.toThrow();
  expect(
    () => new FrameHandlerRegistry([{...registration, type: ''}]),
  ).toThrow();
});
