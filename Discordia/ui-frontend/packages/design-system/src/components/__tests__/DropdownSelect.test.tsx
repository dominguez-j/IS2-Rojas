import {fireEvent, render, screen} from '@testing-library/react-native';

import {DropdownSelect} from '../DropdownSelect';

const options = [
  {label: '7 días', value: '604800'},
  {label: 'Nunca', value: '0'},
];

async function renderDropdown(
  overrides: Partial<Parameters<typeof DropdownSelect>[0]> = {},
) {
  const onValueChange = jest.fn();
  await render(
    <DropdownSelect
      testID="select"
      label="VENCE DESPUÉS DE"
      placeholder="Elegí cuándo vence"
      value="604800"
      onValueChange={onValueChange}
      onBlur={jest.fn()}
      editable
      options={options}
      {...overrides}
    />,
  );
  return {onValueChange};
}

describe('DropdownSelect', () => {
  it('muestra el valor seleccionado cuando hint es ""', async () => {
    await renderDropdown({hint: ''});

    expect(screen.getByTestId('select')).toBeOnTheScreen();
    expect(screen.getByText('7 días')).toBeOnTheScreen();
    expect(screen.queryByText('Elegí cuándo vence')).toBeNull();
  });

  it('abre el panel y aplica la opción elegida', async () => {
    const {onValueChange} = await renderDropdown();

    await fireEvent.press(screen.getByRole('combobox'));
    expect(screen.getByRole('menuitem', {name: 'Nunca'})).toBeOnTheScreen();

    await fireEvent.press(screen.getByRole('menuitem', {name: 'Nunca'}));

    expect(onValueChange).toHaveBeenCalledWith('0');
    expect(screen.queryByRole('menuitem')).toBeNull();
  });

  it('muestra el hint y lo reemplaza cuando hay error', async () => {
    await renderDropdown({hint: 'Ayuda'});
    expect(screen.getByText('Ayuda')).toBeOnTheScreen();

    await renderDropdown({hint: 'Ayuda', error: 'Requerido'});
    expect(screen.getByText('Requerido')).toBeOnTheScreen();
    expect(screen.queryByText('Ayuda')).toBeNull();
  });
});
