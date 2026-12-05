import {
  createContext,
  useCallback,
  useContext,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react';

import {FeedbackToast, type FeedbackToastTone} from './FeedbackToast';

export type ShowToastOptions = {
  message: string;
  tone?: FeedbackToastTone;
  durationMs?: number;
  instantDismiss?: boolean;
  testID?: string;
  onDismiss?: () => void;
};

type ToastContextValue = {
  showToast: (options: ShowToastOptions) => number;
  hideToast: (id?: number) => void;
};

const ToastContext = createContext<ToastContextValue | null>(null);

export function useToast(): ToastContextValue {
  const context = useContext(ToastContext);
  if (!context) {
    throw new Error('useToast debe usarse dentro de <ToastProvider>');
  }
  return context;
}

type ToastState = {
  id: number;
  visible: boolean;
  message: string;
  tone: FeedbackToastTone;
  durationMs?: number;
  instantDismiss?: boolean;
  testID?: string;
  onDismiss?: () => void;
};

const hiddenToast: ToastState = {
  id: 0,
  visible: false,
  message: '',
  tone: 'error',
};

/**
 * Renderiza un único FeedbackToast a nivel raíz para que quede por encima de
 * cualquier pantalla o modal de la app. Se compone en el root layout
 * (apps/client/src/app/_layout.tsx), no dentro de las features.
 */
export function ToastProvider({children}: {children: ReactNode}) {
  const [toast, setToast] = useState<ToastState>(hiddenToast);
  const nextId = useRef(0);

  const showToast = useCallback((options: ShowToastOptions) => {
    const id = ++nextId.current;
    setToast({id, visible: true, tone: 'error', ...options});
    return id;
  }, []);

  const hideToast = useCallback((id?: number) => {
    setToast(current =>
      id === undefined || current.id === id
        ? {...current, visible: false}
        : current,
    );
  }, []);

  const handleDismiss = useCallback(() => {
    const onDismiss = toast.onDismiss;
    setToast(current => ({...current, visible: false}));
    onDismiss?.();
  }, [toast.onDismiss]);

  const value = useMemo(() => ({showToast, hideToast}), [showToast, hideToast]);

  return (
    <ToastContext.Provider value={value}>
      {children}
      <FeedbackToast
        visible={toast.visible}
        message={toast.message}
        tone={toast.tone}
        durationMs={toast.durationMs}
        instantDismiss={toast.instantDismiss}
        onDismiss={handleDismiss}
        testID={toast.testID}
      />
    </ToastContext.Provider>
  );
}
