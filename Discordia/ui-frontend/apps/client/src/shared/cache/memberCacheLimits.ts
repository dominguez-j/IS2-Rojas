import type {WindowLimits} from './SlidingWindow';

export const MEMBER_CACHE_LIMITS: WindowLimits = {
  MAX_CONTENT_STARTING_SIZE: 30, // entradas por servidor
  MAX_CACHE_SIZE: 31_000_000, // bytes lógicos de pertenencias por cuenta (UTF-16)
  MAX_CONTENT_SIZE: 50, // entradas por servidor
  WINDOW_BATCH_SLIDE: 20, // entradas
  CACHE_SIZE_UNIT: 'bytes',
};
