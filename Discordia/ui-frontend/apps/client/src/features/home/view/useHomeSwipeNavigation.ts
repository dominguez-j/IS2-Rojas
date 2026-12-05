import {useCallback, useMemo, useState} from 'react';
import {PanResponder} from 'react-native';

import type {CompactPane} from '../../../shared/hooks/useHomeLayout';

export type HomeSwipeNavigationProps = {
  enabled: boolean;
  mode: string;
  compactPane: CompactPane;
  activeChannelId: string | null;
  activeConversationId: string | null;
  activityVisible: boolean;
  onBackToList: () => void;
  onBackToContent: () => void;
  onOpenFriends: () => void;
  onSelectChannel: (channelId: string) => void;
  onSelectConversation: (conversationId: string) => void;
  onToggleActivity: () => void;
  onToggleMembers: () => void;
};

export function shouldClaimHorizontalSwipe(dx: number, dy: number) {
  return Math.abs(dx) >= 16 && Math.abs(dx) > Math.abs(dy) * 1.25;
}

export function getHomeSwipeDirection(
  dx: number,
  dy: number,
): 'left' | 'right' | null {
  if (Math.abs(dx) < 64 || Math.abs(dx) <= Math.abs(dy) * 1.25) {
    return null;
  }
  return dx < 0 ? 'left' : 'right';
}

export function useHomeSwipeNavigation({
  enabled,
  mode,
  compactPane,
  activeChannelId,
  activeConversationId,
  activityVisible,
  onBackToList,
  onBackToContent,
  onOpenFriends,
  onSelectChannel,
  onSelectConversation,
  onToggleActivity,
  onToggleMembers,
}: HomeSwipeNavigationProps) {
  const [transitionDirection, setTransitionDirection] = useState<
    'left' | 'right' | null
  >(null);

  const handleSwipeLeft = useCallback(() => {
    if (!enabled) return;

    if (mode === 'home') {
      if (compactPane === 'list') {
        if (activeConversationId) {
          setTransitionDirection('left');
          onSelectConversation(activeConversationId);
        } else {
          setTransitionDirection('left');
          onOpenFriends();
        }
      } else if (compactPane === 'content' && !activityVisible) {
        setTransitionDirection('left');
        onToggleActivity();
      }
      return;
    }

    if (compactPane === 'list' && activeChannelId) {
      setTransitionDirection('left');
      onSelectChannel(activeChannelId);
    } else if (compactPane === 'content') {
      setTransitionDirection('left');
      onToggleMembers();
    }
  }, [
    activeChannelId,
    activeConversationId,
    activityVisible,
    compactPane,
    enabled,
    mode,
    onOpenFriends,
    onSelectChannel,
    onSelectConversation,
    onToggleActivity,
    onToggleMembers,
    setTransitionDirection,
  ]);

  const handleSwipeRight = useCallback(() => {
    if (!enabled) return;

    if (mode === 'home' && compactPane === 'content' && activityVisible) {
      setTransitionDirection('right');
      onToggleActivity();
    } else if (compactPane === 'members') {
      setTransitionDirection('right');
      onBackToContent();
    } else if (compactPane === 'content' || compactPane === 'direct-message') {
      setTransitionDirection('right');
      onBackToList();
    }
  }, [
    activityVisible,
    compactPane,
    enabled,
    mode,
    onBackToContent,
    onBackToList,
    onToggleActivity,
    setTransitionDirection,
  ]);

  const clearTransitionDirection = useCallback(
    () => setTransitionDirection(null),
    [],
  );

  return useMemo(() => {
    const panResponder = PanResponder.create({
      onMoveShouldSetPanResponder: (_event, {dx, dy}) =>
        enabled && shouldClaimHorizontalSwipe(dx, dy),
      onPanResponderRelease: (_event, {dx, dy}) => {
        const direction = getHomeSwipeDirection(dx, dy);
        if (direction === 'left') handleSwipeLeft();
        if (direction === 'right') handleSwipeRight();
      },
    });

    return {
      panHandlers: panResponder.panHandlers,
      onSwipeLeft: handleSwipeLeft,
      onSwipeRight: handleSwipeRight,
      transitionDirection,
      clearTransitionDirection,
    };
  }, [
    enabled,
    clearTransitionDirection,
    handleSwipeLeft,
    handleSwipeRight,
    transitionDirection,
  ]);
}
