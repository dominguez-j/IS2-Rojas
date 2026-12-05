import {useMemo} from 'react';
import {PanResponder, View, type GestureResponderEvent} from 'react-native';
import {RecorteTouchSession} from '../../model/avatarRecorte';
import type {RecorteSurfaceProps} from './RecorteSurface.types';

export function RecorteSurface({
  size,
  children,
  onGesture,
}: RecorteSurfaceProps) {
  const responder = useMemo(() => {
    const session = new RecorteTouchSession();
    const points = (event: GestureResponderEvent) =>
      event.nativeEvent.touches
        .slice(0, 2)
        .map(touch => ({x: touch.pageX, y: touch.pageY}));
    return PanResponder.create({
      onStartShouldSetPanResponder: () => true,
      onMoveShouldSetPanResponder: () => true,
      onPanResponderTerminationRequest: () => false,
      onPanResponderGrant: event => {
        session.begin(points(event));
      },
      onPanResponderMove: event => {
        const current = points(event);
        onGesture(session.move(current));
      },
      onPanResponderRelease: () => {
        session.end();
      },
      onPanResponderTerminate: () => {
        session.end();
      },
    });
  }, [onGesture]);
  return (
    <View
      {...responder.panHandlers}
      testID="recorte-surface"
      accessibilityLabel="Área de recorte. Arrastrá para mover el círculo y separá dos dedos para acercar."
      style={{width: size, height: size, overflow: 'hidden'}}>
      {children}
    </View>
  );
}
