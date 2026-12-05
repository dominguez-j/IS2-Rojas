import React from 'react';
import {fireEvent, render, screen} from '@testing-library/react-native';

import type {ServerMember} from '../../server/model/ServerModel';
import {DmProfileSidebar} from '../view/DmProfileSidebar';

const member: ServerMember = {
  id: 'vale',
  name: 'Vale Torres',
  initials: 'VT',
  color: '#EC4899',
  state: 'online',
  username: 'valetorres',
  description: 'Ilustradora y amante de los gatos.',
  createdAt: '2024-02-12',
  joinedAt: '2024-03-01',
};

describe('DmProfileSidebar', () => {
  it('muestra el perfil público del miembro y permite ampliar su avatar', async () => {
    const onAvatarPress = jest.fn();
    const onViewFullProfile = jest.fn();
    await render(
      <DmProfileSidebar
        user={member}
        onAvatarPress={onAvatarPress}
        onViewFullProfile={onViewFullProfile}
      />,
    );

    expect(screen.getAllByText('Vale Torres').length).toBeGreaterThan(0);
    expect(screen.getAllByText('@valetorres').length).toBeGreaterThan(0);
    expect(screen.getByTestId('dm-profile-sidebar').props.style).toEqual(
      expect.arrayContaining([expect.objectContaining({width: 280})]),
    );
    expect(screen.getByTestId('dm-profile-identity').props.style).toEqual(
      expect.objectContaining({
        flexDirection: 'column',
        alignItems: 'flex-start',
      }),
    );
    expect(
      screen.getByTestId('dm-profile-avatar-status-row').props.style,
    ).toEqual(
      expect.objectContaining({
        flexDirection: 'row',
        alignItems: 'center',
      }),
    );
    expect(screen.getByText('1 de marzo de 2024')).toBeTruthy();
    expect(screen.getByTestId('dm-profile-avatar').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#3FB980'}),
      ]),
    );
    expect(screen.queryByTestId('dm-profile-custom-status')).toBeNull();
    await fireEvent.press(
      screen.getByRole('button', {name: 'Ver perfil completo de Vale Torres'}),
    );
    expect(onViewFullProfile).toHaveBeenCalledTimes(1);

    await fireEvent.press(
      screen.getByRole('button', {
        name: 'Ampliar foto del perfil de Vale Torres',
      }),
    );
    expect(onAvatarPress).toHaveBeenCalledTimes(1);
  });

  it('usa el color rojo en el anillo del avatar para No molestar', async () => {
    await render(
      <DmProfileSidebar
        user={{...member, state: 'do-not-disturb'}}
        onAvatarPress={jest.fn()}
      />,
    );

    expect(screen.getByTestId('dm-profile-avatar').props.style).toEqual(
      expect.arrayContaining([
        expect.objectContaining({borderColor: '#F2495C'}),
      ]),
    );
  });
});
