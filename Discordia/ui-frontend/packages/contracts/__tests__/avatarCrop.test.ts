import {isValidAvatarCrop} from '../src/users';

it('valida el círculo en escala entera sin redondear coordenadas', () => {
  const crop = {
    width: 1920,
    height: 1080,
    centerX: 5000,
    centerY: 5000,
    radius: 10000,
  };
  expect(isValidAvatarCrop(crop)).toBe(true);
  expect(isValidAvatarCrop({...crop, centerX: 0})).toBe(false);
  expect(isValidAvatarCrop({...crop, centerY: 2500, radius: 8000})).toBe(false);
  expect(isValidAvatarCrop({...crop, radius: 10001})).toBe(false);
  expect(isValidAvatarCrop({...crop, width: 1.5})).toBe(false);
});
