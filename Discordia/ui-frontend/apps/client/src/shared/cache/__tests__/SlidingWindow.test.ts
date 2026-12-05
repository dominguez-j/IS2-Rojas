import {SlidingWindow} from '../SlidingWindow';

const limits = {
  MAX_CONTENT_STARTING_SIZE: 10,
  MAX_CACHE_SIZE: 100,
  MAX_CONTENT_SIZE: 40,
  WINDOW_BATCH_SLIDE: 25,
};
const rows = (offset: number, count: number) =>
  Array.from({length: count}, (_, i) => ({
    id: '' + (i + offset),
    name: 'Canal ' + (i + offset),
  }));
const create = () =>
  new SlidingWindow(
    limits,
    (row: {id: string; name: string}) => row.id,
    (a, b) => a.name === b.name,
  );

it('crece de diez a treinta y cinco y luego desplaza el lote sin superar cuarenta', () => {
  const window = create();
  window.publish(rows(0, 10), {}, 0, 150);
  expect(window.target('forward')).toEqual({offset: 0, count: 35});
  window.publish(rows(0, 35), {}, 0, 150);
  expect(window.target('forward')).toEqual({offset: 20, count: 40});
  window.publish(rows(20, 40), {}, 20, 150);
  expect(window.target('forward')).toEqual({offset: 45, count: 40});
  expect(window.target('backward')).toEqual({offset: 0, count: 40});
});

it('reutiliza objetos por ID y actualiza solo los valores modificados', () => {
  const window = create();
  window.publish(rows(0, 40), {}, 0, 150);
  const unchanged = window.value.items[25];
  window.publish(
    rows(25, 40).map(row => (row.id === '30' ? {...row, name: 'Nuevo'} : row)),
    {},
    25,
    150,
  );
  expect(window.value.items[0]).toBe(unchanged);
  expect(window.value.items.find(row => row.id === '30')?.name).toBe('Nuevo');
  expect(window.value.items).toHaveLength(40);
});

it('rechaza límites inválidos y limita los datos publicados', () => {
  expect(
    () =>
      new SlidingWindow(
        {...limits, MAX_CONTENT_STARTING_SIZE: 50},
        String,
        Object.is,
      ),
  ).toThrow(RangeError);
  const window = create();
  window.publish(rows(0, 200), {}, 0, 200);
  expect(window.value.items).toHaveLength(40);
  window.clear();
  expect(window.value.items).toEqual([]);
});
