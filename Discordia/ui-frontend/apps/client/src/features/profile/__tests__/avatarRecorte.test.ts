import {isValidAvatarCrop} from '@discordia/contracts';
import {
  applyRecorteGesture,
  RecorteTouchSession,
  constrainRecorte,
  gestureBetween,
  recorteGeometry,
  type RecorteState,
} from '../model/avatarRecorte';

const initial = (): RecorteState => ({
  crop: {width: 800, height: 600, centerX: 5000, centerY: 5000, radius: 8000},
  anchor: {x: 200, y: 200},
});

it('un zoom hacia adentro reduce el radio enviado al backend y amplía la imagen', () => {
  const before = initial();
  const after = applyRecorteGesture(before, {dx: 0, dy: 0, zoom: 2}, 400);
  expect(after.crop.radius).toBe(4000);
  expect(recorteGeometry(after, 400).imageWidth).toBe(
    recorteGeometry(before, 400).imageWidth * 2,
  );
  expect(after.crop.centerX).toBe(5000);
});

it('permite recorrer hasta los extremos de una imagen aunque el círculo alcance el borde de la vista', () => {
  const state = applyRecorteGesture(
    initial(),
    {dx: 10000, dy: -10000, zoom: 1},
    400,
  );
  expect(state.crop.centerX).toBe(7000);
  expect(state.crop.centerY).toBe(4000);
  expect(state.anchor.x).toBeLessThanOrEqual(260);
  expect(isValidAvatarCrop(state.crop)).toBe(true);
});

it.each([
  [100000, 1],
  [1, 100000],
  [800, 600],
  [601, 799],
])(
  'mantiene enteros válidos para %sx%s tras arrastres y zoom extremos',
  (width, height) => {
    let state: RecorteState = {
      crop: {width, height, centerX: 5000, centerY: 5000, radius: 10000},
      anchor: {x: 200, y: 200},
    };
    for (const zoom of [100000, 0.00001, 1.2, 0.8]) {
      state = applyRecorteGesture(state, {dx: -500, dy: 500, zoom}, 400);
      expect(isValidAvatarCrop(state.crop)).toBe(true);
    }
  },
);

it('convierte dos dedos separados en zoom y reinicia la referencia al quitar un dedo', () => {
  expect(
    gestureBetween(
      [
        {x: 0, y: 0},
        {x: 10, y: 0},
      ],
      [
        {x: -5, y: 2},
        {x: 15, y: 2},
      ],
    ),
  ).toEqual({dx: 0, dy: 2, zoom: 2});
  expect(
    gestureBetween(
      [{x: 0, y: 0}],
      [
        {x: 0, y: 0},
        {x: 10, y: 0},
      ],
    ),
  ).toEqual({dx: 0, dy: 0, zoom: 1});
});

it('corrige los redondeos del centro hacia el interior del círculo', () => {
  const crop = constrainRecorte({
    width: 801,
    height: 603,
    centerX: 0,
    centerY: 10000,
    radius: 9999,
  });
  expect(isValidAvatarCrop(crop)).toBe(true);
});

it('reinicia la sesión táctil nativa al liberar el gesto para no heredar desplazamientos', () => {
  const session = new RecorteTouchSession();
  session.begin([{x: 10, y: 20}]);
  expect(session.move([{x: 30, y: 25}])).toEqual({dx: 20, dy: 5, zoom: 1});
  session.end();
  expect(session.move([{x: 50, y: 50}])).toEqual({dx: 0, dy: 0, zoom: 1});
});
