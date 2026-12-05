/** @jest-environment jsdom */
import {act} from 'react';
import {createRoot, type Root} from 'react-dom/client';
import {RecorteSurface} from '../view/components/RecorteSurface.web';

let root: Root;
let container: HTMLDivElement;
beforeEach(() => {
  Object.assign(globalThis, {IS_REACT_ACT_ENVIRONMENT: true});
  container = document.createElement('div');
  document.body.appendChild(container);
  root = createRoot(container);
});
afterEach(async () => {
  await act(async () => root.unmount());
  container.remove();
});

async function setup() {
  const onGesture = jest.fn();
  await act(async () =>
    root.render(
      <RecorteSurface size={400} onGesture={onGesture}>
        <span>Foto</span>
      </RecorteSurface>,
    ),
  );
  const surface = container.querySelector<HTMLDivElement>(
    '[data-testid="recorte-surface"]',
  )!;
  surface.setPointerCapture = jest.fn();
  return {surface, onGesture};
}
async function pointer(
  target: HTMLElement,
  type: string,
  id: number,
  x: number,
  y: number,
) {
  const event = new Event(type, {bubbles: true, cancelable: true});
  Object.assign(event, {
    pointerId: id,
    clientX: x,
    clientY: y,
    pointerType: 'mouse',
    button: 0,
  });
  await act(async () => {
    target.dispatchEvent(event);
  });
}

it('arrastra solo mientras se mantiene presionado y cambia la mano de grab a grabbing', async () => {
  const {surface, onGesture} = await setup();
  await pointer(surface, 'pointermove', 1, 100, 100);
  expect(onGesture).not.toHaveBeenCalled();
  await pointer(surface, 'pointerdown', 1, 100, 100);
  expect(surface.style.cursor).toBe('grabbing');
  expect(surface.setPointerCapture).toHaveBeenCalledWith(1);
  await pointer(surface, 'pointermove', 1, 120, 110);
  expect(onGesture).toHaveBeenLastCalledWith({dx: 20, dy: 10, zoom: 1});
  await pointer(surface, 'pointerup', 1, 120, 110);
  expect(surface.style.cursor).toBe('grab');
  onGesture.mockClear();
  await pointer(surface, 'pointermove', 1, 160, 110);
  expect(onGesture).not.toHaveBeenCalled();
});

it('separa dos puntos para acercar y cancela correctamente un gesto interrumpido', async () => {
  const {surface, onGesture} = await setup();
  await pointer(surface, 'pointerdown', 1, 100, 100);
  await pointer(surface, 'pointerdown', 2, 200, 100);
  await pointer(surface, 'pointermove', 2, 300, 100);
  expect(onGesture).toHaveBeenLastCalledWith({dx: 50, dy: 0, zoom: 2});
  await pointer(surface, 'pointercancel', 1, 100, 100);
  await pointer(surface, 'pointercancel', 2, 300, 100);
  expect(surface.style.cursor).toBe('grab');
});

it('usa la rueda sin desplazar la página y permite mover el círculo por teclado', async () => {
  const {surface, onGesture} = await setup();
  const wheel = new WheelEvent('wheel', {
    deltaY: -100,
    bubbles: true,
    cancelable: true,
  });
  await act(async () => {
    surface.dispatchEvent(wheel);
  });
  expect(wheel.defaultPrevented).toBe(true);
  expect(onGesture.mock.calls[0][0].zoom).toBeGreaterThan(1);
  await act(async () => {
    surface.dispatchEvent(
      new KeyboardEvent('keydown', {key: 'ArrowRight', bubbles: true}),
    );
  });
  expect(onGesture).toHaveBeenLastCalledWith({dx: 10, dy: 0, zoom: 1});
});
