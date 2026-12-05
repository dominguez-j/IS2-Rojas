import {fireEvent, render, screen} from '@testing-library/react-native';

import {ColorPicker} from '../ColorPicker';

it('elige un color desde una muestra visual en mobile', async () => {
  const onColorChange = jest.fn();
  await render(<ColorPicker color="#5865F2" onColorChange={onColorChange} />);

  await fireEvent.press(
    screen.getByRole('button', {name: 'Elegir color #F23030'}),
  );

  expect(onColorChange).toHaveBeenCalledWith('#F23030');
});
