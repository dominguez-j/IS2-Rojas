import type {ReactNode} from 'react';
import type {RecorteGesture} from '../../model/avatarRecorte';

export type RecorteSurfaceProps = {
  size: number;
  children: ReactNode;
  onGesture: (gesture: RecorteGesture) => void;
};
