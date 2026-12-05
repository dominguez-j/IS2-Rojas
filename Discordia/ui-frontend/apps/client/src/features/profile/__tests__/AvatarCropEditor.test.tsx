import {
  fireEvent,
  render,
  screen,
  userEvent,
} from '@testing-library/react-native';
import {isValidAvatarCrop, type AvatarCrop} from '@discordia/contracts';
import {AvatarCropEditor} from '../view/components/AvatarCropEditor';

it('muestra un editor visual sin porcentajes y convierte el zoom en un recorte válido', async () => {
  const onConfirm = jest.fn();
  const initialCrop: AvatarCrop = {
    width: 800,
    height: 600,
    centerX: 5000,
    centerY: 5000,
    radius: 10000,
  };
  await render(
    <AvatarCropEditor
      uri="file:///avatar.png"
      initialCrop={initialCrop}
      onCancel={jest.fn()}
      onConfirm={onConfirm}
    />,
  );
  expect(screen.queryByText(/%/)).toBeNull();
  const user = userEvent.setup({delay: 0});
  await user.press(screen.getByRole('button', {name: 'Acercar'}));
  await user.press(screen.getByRole('button', {name: 'Recortar'}));
  const crop = onConfirm.mock.calls[0][0];
  expect(crop.radius).toBeLessThan(10000);
  expect(crop.centerX).toBe(5000);
  expect(crop.centerY).toBe(5000);
  expect(isValidAvatarCrop(crop)).toBe(true);
});

it('permite cancelar el recorte sin aplicar los cambios', async () => {
  const onCancel = jest.fn();
  const onConfirm = jest.fn();
  await render(
    <AvatarCropEditor
      uri="file:///avatar.png"
      initialCrop={{
        width: 800,
        height: 600,
        centerX: 5000,
        centerY: 5000,
        radius: 8000,
      }}
      onCancel={onCancel}
      onConfirm={onConfirm}
    />,
  );
  fireEvent.press(screen.getByRole('button', {name: 'Cancelar recorte'}));
  expect(onCancel).toHaveBeenCalledTimes(1);
  expect(onConfirm).not.toHaveBeenCalled();
});
