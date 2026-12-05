import {AppState} from 'react-native';

export function subscribeToUserActivity(onActivity: () => void) {
  const appStateSubscription = AppState.addEventListener('change', state => {
    if (state === 'active') onActivity();
  });
  const activityEvents = [
    'pointerdown',
    'pointermove',
    'keydown',
    'touchstart',
  ];

  if (typeof window !== 'undefined' && window.addEventListener) {
    for (const eventName of activityEvents) {
      window.addEventListener(eventName, onActivity, {passive: true});
    }
  }

  return () => {
    appStateSubscription.remove();
    if (typeof window !== 'undefined' && window.removeEventListener) {
      for (const eventName of activityEvents) {
        window.removeEventListener(eventName, onActivity);
      }
    }
  };
}
