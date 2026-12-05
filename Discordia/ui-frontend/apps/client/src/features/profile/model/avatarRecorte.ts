import type {AvatarCrop} from '@discordia/contracts';

export type Point = {x: number; y: number};
export type RecorteGesture = {dx: number; dy: number; zoom: number};
export type RecorteState = {crop: AvatarCrop; anchor: Point};
const clamp = (value: number, min: number, max: number) =>
  Math.max(min, Math.min(max, value));

/** Redondea hacia adentro para respetar las mismas desigualdades enteras del backend. */
export function constrainRecorte(crop: AvatarCrop): AvatarCrop {
  const radius = clamp(Math.round(crop.radius), 1, 10000);
  const diameter = Math.min(crop.width, crop.height) * radius;
  const marginX = Math.ceil(diameter / (2 * crop.width));
  const marginY = Math.ceil(diameter / (2 * crop.height));
  return {
    ...crop,
    radius,
    centerX: clamp(Math.round(crop.centerX), marginX, 10000 - marginX),
    centerY: clamp(Math.round(crop.centerY), marginY, 10000 - marginY),
  };
}

export function recorteGeometry(state: RecorteState, size: number) {
  const diameter = size * 0.7;
  const scale =
    (diameter * 10000) /
    (Math.min(state.crop.width, state.crop.height) * state.crop.radius);
  const imageWidth = state.crop.width * scale;
  const imageHeight = state.crop.height * scale;
  return {
    diameter,
    imageWidth,
    imageHeight,
    left: state.anchor.x - (imageWidth * state.crop.centerX) / 10000,
    top: state.anchor.y - (imageHeight * state.crop.centerY) / 10000,
  };
}

/** El círculo se arrastra sobre la imagen; el zoom amplía la imagen alrededor de su centro. */
export function applyRecorteGesture(
  state: RecorteState,
  gesture: RecorteGesture,
  size: number,
): RecorteState {
  if (
    ![gesture.dx, gesture.dy, gesture.zoom].every(Number.isFinite) ||
    gesture.zoom <= 0
  )
    return state;
  const {diameter, imageWidth, imageHeight} = recorteGeometry(state, size);
  const edge = diameter / 2;
  const dx = gesture.dx;
  const dy = gesture.dy;
  const moved = constrainRecorte({
    ...state.crop,
    centerX: state.crop.centerX + (dx * 10000) / imageWidth,
    centerY: state.crop.centerY + (dy * 10000) / imageHeight,
  });
  const anchor = {
    x: clamp(
      state.anchor.x +
        ((moved.centerX - state.crop.centerX) * imageWidth) / 10000,
      edge,
      size - edge,
    ),
    y: clamp(
      state.anchor.y +
        ((moved.centerY - state.crop.centerY) * imageHeight) / 10000,
      edge,
      size - edge,
    ),
  };
  return {
    anchor,
    crop: constrainRecorte({...moved, radius: moved.radius / gesture.zoom}),
  };
}

/** Al agregar o quitar un dedo se reinicia la referencia para evitar saltos. */
export function gestureBetween(
  previous: Point[],
  current: Point[],
): RecorteGesture {
  if (!previous.length || previous.length !== current.length)
    return {dx: 0, dy: 0, zoom: 1};
  const midpoint = (points: Point[]): Point => {
    const [first, second] = points;
    if (!first) return {x: 0, y: 0};
    return second
      ? {x: (first.x + second.x) / 2, y: (first.y + second.y) / 2}
      : first;
  };
  const distance = (points: Point[]) => {
    const [first, second] = points;
    return first && second
      ? Math.hypot(second.x - first.x, second.y - first.y)
      : 0;
  };
  const before = midpoint(previous);
  const after = midpoint(current);
  const oldDistance = previous.length > 1 ? distance(previous) : 0;
  return {
    dx: after.x - before.x,
    dy: after.y - before.y,
    zoom: oldDistance > 0 ? distance(current) / oldDistance : 1,
  };
}

/** Referencia efímera de un gesto nativo; no contiene estado de presentación de React. */
export class RecorteTouchSession {
  private previous: Point[] = [];

  begin(points: Point[]): void {
    this.previous = points;
  }
  move(points: Point[]): RecorteGesture {
    const change = gestureBetween(this.previous, points);
    this.previous = points;
    return change;
  }
  end(): void {
    this.previous = [];
  }
}
