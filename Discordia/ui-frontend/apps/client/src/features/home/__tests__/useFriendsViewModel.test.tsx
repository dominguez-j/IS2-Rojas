import {act, renderHook} from '@testing-library/react-native';

import {useFriendsViewModel} from '../viewmodel/useFriendsViewModel';

describe('useFriendsViewModel', () => {
  it('arranca en el tab "all" y cambia con selectFriendsTab', async () => {
    const {result} = await renderHook(() => useFriendsViewModel());

    expect(result.current.friendsTab).toBe('all');

    await act(async () => {
      result.current.selectFriendsTab('online');
    });

    expect(result.current.friendsTab).toBe('online');
  });
});
