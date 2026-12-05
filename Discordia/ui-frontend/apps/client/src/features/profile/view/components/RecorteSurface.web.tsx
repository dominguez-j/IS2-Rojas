import {useEffect, useRef, useState} from 'react';
import {gestureBetween, type Point} from '../../model/avatarRecorte';
import type {RecorteSurfaceProps} from './RecorteSurface.types';

/** Pointer capture mantiene el arrastre aunque el cursor salga de la imagen. */
export function RecorteSurface({
  size,
  children,
  onGesture,
}: RecorteSurfaceProps) {
  const element = useRef<HTMLDivElement>(null);
  const pointers = useRef(new Map<number, Point>());
  const [dragging, setDragging] = useState(false);
  useEffect(() => {
    const target = element.current;
    if (!target) return;
    const wheel = (event: WheelEvent) => {
      event.preventDefault();
      const unit =
        event.deltaMode === 1 ? 16 : event.deltaMode === 2 ? size : 1;
      const delta = Math.max(-150, Math.min(150, event.deltaY * unit));
      onGesture({dx: 0, dy: 0, zoom: Math.exp(-delta * 0.002)});
    };
    target.addEventListener('wheel', wheel, {passive: false});
    return () => target.removeEventListener('wheel', wheel);
  }, [onGesture, size]);
  const end = (id: number) => {
    pointers.current.delete(id);
    setDragging(pointers.current.size > 0);
  };
  return (
    <div
      ref={element}
      data-testid="recorte-surface"
      role="region"
      tabIndex={0}
      aria-label="Área de recorte. Arrastrá para mover el círculo; usá la rueda o dos dedos para acercar."
      style={{
        width: size,
        height: size,
        position: 'relative',
        overflow: 'hidden',
        touchAction: 'none',
        userSelect: 'none',
        cursor: dragging ? 'grabbing' : 'grab',
      }}
      onPointerDown={event => {
        if (event.pointerType === 'mouse' && event.button !== 0) return;
        event.preventDefault();
        event.currentTarget.focus();
        event.currentTarget.setPointerCapture(event.pointerId);
        pointers.current.set(event.pointerId, {
          x: event.clientX,
          y: event.clientY,
        });
        setDragging(true);
      }}
      onPointerMove={event => {
        if (!pointers.current.has(event.pointerId)) return;
        const previous = [...pointers.current.values()].slice(0, 2);
        pointers.current.set(event.pointerId, {
          x: event.clientX,
          y: event.clientY,
        });
        onGesture(
          gestureBetween(previous, [...pointers.current.values()].slice(0, 2)),
        );
      }}
      onPointerUp={event => end(event.pointerId)}
      onPointerCancel={event => end(event.pointerId)}
      onLostPointerCapture={event => end(event.pointerId)}
      onKeyDown={event => {
        const delta = size * 0.025;
        const changes = {
          ArrowLeft: [-delta, 0, 1],
          ArrowRight: [delta, 0, 1],
          ArrowUp: [0, -delta, 1],
          ArrowDown: [0, delta, 1],
          '+': [0, 0, 1.1],
          '=': [0, 0, 1.1],
          '-': [0, 0, 1 / 1.1],
        } as const;
        const change = changes[event.key as keyof typeof changes];
        if (!change) return;
        event.preventDefault();
        onGesture({dx: change[0], dy: change[1], zoom: change[2]});
      }}>
      {children}
    </div>
  );
}
