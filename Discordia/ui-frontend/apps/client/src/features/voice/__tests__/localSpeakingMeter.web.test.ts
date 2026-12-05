import type * as LocalSpeakingMeter from '../data/localSpeakingMeter';

const mockAnalyser: {
  volume: number;
  calculateVolume: jest.Mock<number, []>;
  cleanup: jest.Mock<Promise<void>, []>;
} = {
  volume: 0,
  calculateVolume: jest.fn((): number => mockAnalyser.volume),
  cleanup: jest.fn(async () => {}),
};
const mockCreateAudioAnalyser = jest.fn((..._args: unknown[]) => mockAnalyser);

jest.mock('livekit-client', () => ({
  createAudioAnalyser: (...args: unknown[]) => mockCreateAudioAnalyser(...args),
}));

// El preset de Jest resuelve la variante .native; acá se prueba la de web.
const {watchLocalSpeaking} = jest.requireActual<typeof LocalSpeakingMeter>(
  '../data/localSpeakingMeter.ts',
);

type Track = Parameters<typeof watchLocalSpeaking>[0];
const track = {} as Track;

describe('watchLocalSpeaking (web)', () => {
  beforeEach(() => {
    jest.useFakeTimers();
    jest.clearAllMocks();
    mockAnalyser.volume = 0;
  });
  afterEach(() => jest.useRealTimers());

  it('avisa en cuanto hay voz, sin esperar al servidor', () => {
    const onChange = jest.fn();
    watchLocalSpeaking(track, onChange);

    mockAnalyser.volume = 0.2;
    jest.advanceTimersByTime(50);

    expect(onChange).toHaveBeenCalledWith(true);
  });

  it('se apaga recién después de un silencio corto, no entre palabras', () => {
    const onChange = jest.fn();
    watchLocalSpeaking(track, onChange);
    mockAnalyser.volume = 0.2;
    jest.advanceTimersByTime(50);

    mockAnalyser.volume = 0;
    jest.advanceTimersByTime(200);
    expect(onChange).toHaveBeenLastCalledWith(true);

    jest.advanceTimersByTime(300);
    expect(onChange).toHaveBeenLastCalledWith(false);
  });

  it('ignora el ruido por debajo del umbral', () => {
    const onChange = jest.fn();
    watchLocalSpeaking(track, onChange);

    mockAnalyser.volume = 0.01;
    jest.advanceTimersByTime(500);

    expect(onChange).not.toHaveBeenCalled();
  });

  it('al detenerlo deja de medir y libera el analizador', () => {
    const onChange = jest.fn();
    const stop = watchLocalSpeaking(track, onChange);

    stop?.();
    mockAnalyser.volume = 0.2;
    jest.advanceTimersByTime(200);

    expect(onChange).not.toHaveBeenCalled();
    expect(mockAnalyser.cleanup).toHaveBeenCalled();
  });

  it('sin soporte de audio en el navegador no mide', () => {
    mockCreateAudioAnalyser.mockImplementationOnce(() => {
      throw new Error('AudioContext no disponible');
    });

    expect(watchLocalSpeaking(track, jest.fn())).toBeNull();
  });
});
