import {useCallback, useState} from 'react';

import type {FriendsTab} from '../model/HomeModel';

/** Filtro activo del panel de amigos. */
export function useFriendsViewModel() {
  const [friendsTab, setFriendsTab] = useState<FriendsTab>('all');

  const selectFriendsTab = useCallback((tab: FriendsTab) => {
    setFriendsTab(tab);
  }, []);

  return {friendsTab, selectFriendsTab};
}
