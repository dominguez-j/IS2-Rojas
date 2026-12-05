import type {WindowLimits} from './SlidingWindow';

export const SERVER_LIST_CACHE_LIMITS: WindowLimits = {
  MAX_CONTENT_STARTING_SIZE: 30,
  MAX_CACHE_SIZE: 100,
  MAX_CONTENT_SIZE: 70,
  WINDOW_BATCH_SLIDE: 20,
  CACHE_SIZE_UNIT: 'entries',
};
