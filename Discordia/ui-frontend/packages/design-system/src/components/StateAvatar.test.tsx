import {render, screen} from '@testing-library/react-native';

import {StateAvatar} from './StateAvatar';

describe('StateAvatar', () => {
  it('applies the state color to the avatar ring and activity indicator', async () => {
    await render(
      <StateAvatar
        label="VT"
        size={48}
        stateColor="#3FB980"
        testID="state-avatar"
        indicatorTestID="state-indicator"
      />,
    );

    expect(screen.getByTestId('state-avatar').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#3FB980'}),
      ]),
    );
    expect(screen.getByTestId('state-indicator').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({backgroundColor: '#3FB980'}),
      ]),
    );
  });
});
