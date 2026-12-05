import {act, renderHook} from '@testing-library/react-native';

import {
  getHomeSwipeDirection,
  shouldClaimHorizontalSwipe,
  useHomeSwipeNavigation,
  type HomeSwipeNavigationProps,
} from '../view/useHomeSwipeNavigation';

function swipe(
  handlers: ReturnType<typeof useHomeSwipeNavigation>,
  dx: number,
  dy = 0,
) {
  const direction = getHomeSwipeDirection(dx, dy);
  if (direction === 'left') {
    handlers.onSwipeLeft();
  } else if (direction === 'right') {
    handlers.onSwipeRight();
  }
}

describe('useHomeSwipeNavigation', () => {
  it('swipes between the server channel list, channel and members', async () => {
    const onSelectChannel = jest.fn();
    const onToggleMembers = jest.fn();
    const onBackToContent = jest.fn();
    const initialProps: HomeSwipeNavigationProps = {
      enabled: true,
      mode: 'server',
      compactPane: 'list' as const,
      activeChannelId: 'channel-1',
      activeConversationId: null,
      activityVisible: false,
      onBackToList: jest.fn(),
      onBackToContent,
      onOpenFriends: jest.fn(),
      onSelectChannel,
      onSelectConversation: jest.fn(),
      onToggleActivity: jest.fn(),
      onToggleMembers,
    };
    const {result, rerender} = await renderHook(
      (props: HomeSwipeNavigationProps) => useHomeSwipeNavigation(props),
      {initialProps},
    );

    await act(async () => swipe(result.current, -100));
    expect(onSelectChannel).toHaveBeenCalledWith('channel-1');
    expect(result.current.transitionDirection).toBe('left');

    await rerender({...initialProps, compactPane: 'content'});
    await act(async () => swipe(result.current, -100));
    expect(onToggleMembers).toHaveBeenCalledTimes(1);

    await rerender({...initialProps, compactPane: 'members'});
    await act(async () => swipe(result.current, 100));
    expect(onBackToContent).toHaveBeenCalledTimes(1);
    expect(result.current.transitionDirection).toBe('right');
  });

  it('swipes from the DM list to the active conversation and back', async () => {
    const onSelectConversation = jest.fn();
    const onBackToList = jest.fn();
    const initialProps: HomeSwipeNavigationProps = {
      enabled: true,
      mode: 'home',
      compactPane: 'list' as const,
      activeChannelId: null,
      activeConversationId: 'dm-1',
      activityVisible: false,
      onBackToList,
      onBackToContent: jest.fn(),
      onOpenFriends: jest.fn(),
      onSelectChannel: jest.fn(),
      onSelectConversation,
      onToggleActivity: jest.fn(),
      onToggleMembers: jest.fn(),
    };
    const {result, rerender} = await renderHook(
      (props: HomeSwipeNavigationProps) => useHomeSwipeNavigation(props),
      {initialProps},
    );

    await act(async () => swipe(result.current, -100));
    expect(onSelectConversation).toHaveBeenCalledWith('dm-1');

    await rerender({...initialProps, compactPane: 'direct-message'});
    await act(async () => swipe(result.current, 100));
    expect(onBackToList).toHaveBeenCalledTimes(1);
  });

  it('swipes between friends and activity on the compact home screen', async () => {
    const onToggleActivity = jest.fn();
    const initialProps: HomeSwipeNavigationProps = {
      enabled: true,
      mode: 'home',
      compactPane: 'content',
      activeChannelId: null,
      activeConversationId: null,
      activityVisible: false,
      onBackToList: jest.fn(),
      onBackToContent: jest.fn(),
      onOpenFriends: jest.fn(),
      onSelectChannel: jest.fn(),
      onSelectConversation: jest.fn(),
      onToggleActivity,
      onToggleMembers: jest.fn(),
    };
    const {result, rerender} = await renderHook(
      (props: HomeSwipeNavigationProps) => useHomeSwipeNavigation(props),
      {initialProps},
    );

    await act(async () => swipe(result.current, -100));
    expect(onToggleActivity).toHaveBeenCalledTimes(1);

    await rerender({...initialProps, activityVisible: true});
    await act(async () => swipe(result.current, 100));
    expect(onToggleActivity).toHaveBeenCalledTimes(2);
  });

  it('does not navigate for vertical gestures or when compact mode is disabled', async () => {
    const onOpenFriends = jest.fn();
    const initialProps: HomeSwipeNavigationProps = {
      enabled: true,
      mode: 'home',
      compactPane: 'list' as const,
      activeChannelId: null,
      activeConversationId: null,
      activityVisible: false,
      onBackToList: jest.fn(),
      onBackToContent: jest.fn(),
      onOpenFriends,
      onSelectChannel: jest.fn(),
      onSelectConversation: jest.fn(),
      onToggleActivity: jest.fn(),
      onToggleMembers: jest.fn(),
    };
    const {result, rerender} = await renderHook(
      (props: HomeSwipeNavigationProps) => useHomeSwipeNavigation(props),
      {initialProps},
    );

    await act(async () => swipe(result.current, 20, 80));
    expect(onOpenFriends).not.toHaveBeenCalled();

    await rerender({...initialProps, enabled: false});
    await act(async () => swipe(result.current, -100));
    expect(onOpenFriends).not.toHaveBeenCalled();
  });

  it('claims only deliberate horizontal swipes and ignores short or vertical drags', () => {
    expect(shouldClaimHorizontalSwipe(20, 4)).toBe(true);
    expect(shouldClaimHorizontalSwipe(12, 1)).toBe(false);
    expect(shouldClaimHorizontalSwipe(80, 90)).toBe(false);
    expect(getHomeSwipeDirection(-100, 10)).toBe('left');
    expect(getHomeSwipeDirection(100, 10)).toBe('right');
    expect(getHomeSwipeDirection(40, 0)).toBeNull();
    expect(getHomeSwipeDirection(100, 100)).toBeNull();
  });
});
