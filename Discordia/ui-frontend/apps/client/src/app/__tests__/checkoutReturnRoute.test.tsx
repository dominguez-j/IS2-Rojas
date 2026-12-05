import {fireEvent, render, screen} from '@testing-library/react-native';
import {useLocalSearchParams} from 'expo-router';
import {Platform} from 'react-native';

import CheckoutReturnRoute from '../checkout-return';

jest.mock('expo-router', () => ({
  Redirect: () => null,
  useLocalSearchParams: jest.fn(),
  useRouter: () => ({replace: mockReplace}),
}));

const mockReplace = jest.fn();
const assign = jest.fn();
const replace = jest.fn();
const originalWindow = globalThis.window;

beforeEach(() => {
  jest.replaceProperty(Platform, 'OS', 'web');
  Object.defineProperty(globalThis, 'window', {
    value: {...originalWindow, location: {assign, replace}},
    configurable: true,
    writable: true,
  });
  jest.mocked(useLocalSearchParams).mockReturnValue({
    external_reference: 'purchase-1',
    status: 'approved',
  });
});

afterEach(() => {
  Object.defineProperty(globalThis, 'window', {
    value: originalWindow,
    configurable: true,
    writable: true,
  });
  jest.clearAllMocks();
});

const APP_URL =
  'discordia://points?external_reference=purchase-1&status=approved';

test('reabre la app en puntos con los datos de la compra', async () => {
  await render(<CheckoutReturnRoute />);

  expect(replace).toHaveBeenCalledWith(APP_URL);
  await fireEvent.press(screen.getByText('Abrir Discordia'));
  expect(assign).toHaveBeenCalledWith(APP_URL);
});

test('permite seguir en la web con la misma compra', async () => {
  await render(<CheckoutReturnRoute />);

  await fireEvent.press(screen.getByText('Seguir en la web'));

  expect(mockReplace).toHaveBeenCalledWith({
    pathname: '/points',
    params: {external_reference: 'purchase-1', status: 'approved'},
  });
});
