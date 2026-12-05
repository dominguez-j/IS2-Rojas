import {useCallback, useEffect, useRef, useState} from 'react';

import {ServerEmojiError} from '../model/ServerEmojiErrors';
import {
  describeEmojiRejection,
  validateEmojiUpload,
} from '../model/ServerEmojiModel';
import type {
  EmojiUploadFile,
  PickEmojiImageResult,
  ServerEmoji,
} from '../model/ServerEmojiModel';
import type {ServerEmojiRepository} from '../model/ServerEmojiRepository';
import {useServerEmojiCatalog} from './useServerEmojiCatalog';

type ServerEmojisViewModelInput = {
  serverId: string;
  repository: ServerEmojiRepository;
  pickImage: () => Promise<PickEmojiImageResult>;
  /** Cada cuánto se consulta el resultado de los emojis en proceso. */
  pollMs?: number;
  /** Tope de espera; después la fila sigue "Procesando" hasta volver a abrir la pantalla. */
  pollTimeoutMs?: number;
};

const DEFAULT_POLL_MS = 2000;
const DEFAULT_POLL_TIMEOUT_MS = 2 * 60 * 1000;

const PICK_ERRORS: Record<
  Exclude<PickEmojiImageResult, {ok: true}>['reason'],
  string | null
> = {
  canceled: null,
  'permission-denied': 'Permití el acceso a tus fotos para elegir una imagen.',
  'unsupported-format': 'El archivo tiene que ser una imagen PNG, WebP o GIF.',
  'file-too-large': 'La imagen debe pesar como máximo 5 MB.',
};

/**
 * Solapa de emojis de los ajustes: catálogo con su capacidad, carga (nombre + imagen) y
 * eliminación con confirmación. Ocultar la gestión a quien no tiene `manage_emojis` es
 * cosmético: server-service responde 403 igual.
 *
 * Un emoji recién subido queda pendiente hasta que el servicio de imágenes lo valida: mientras
 * haya alguno, se vuelve a pedir el catálogo y se avisa cuando queda listo o rechazado.
 */
export function useServerEmojisViewModel({
  serverId,
  repository,
  pickImage,
  pollMs = DEFAULT_POLL_MS,
  pollTimeoutMs = DEFAULT_POLL_TIMEOUT_MS,
}: ServerEmojisViewModelInput) {
  const {
    catalog,
    setCatalog,
    isLoading,
    error: loadError,
    reload,
  } = useServerEmojiCatalog(repository, serverId);
  const [name, setName] = useState('');
  const [file, setFile] = useState<EmojiUploadFile | null>(null);
  const [isUploading, setIsUploading] = useState(false);
  const [deleteTarget, setDeleteTarget] = useState<ServerEmoji | null>(null);
  const [isDeleting, setIsDeleting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [success, setSuccess] = useState<string | null>(null);

  // Lo que se lista en la solapa: vigentes, en proceso y rechazados. Los eliminados quedan
  // en el catálogo solo para el historial de mensajes.
  const visible =
    catalog?.emojis.filter(
      emoji => emoji.available || emoji.status !== 'AVAILABLE',
    ) ?? [];
  const pendingIds = (catalog?.emojis ?? [])
    .filter(emoji => emoji.status === 'PENDING')
    .map(emoji => emoji.id)
    .join(',');
  const watched = useRef(new Set<string>());

  useEffect(() => {
    if (pendingIds === '') return;
    const startedAt = Date.now();
    const timer = setInterval(() => {
      if (Date.now() - startedAt > pollTimeoutMs) {
        clearInterval(timer);
        return;
      }
      void reload().then(next => {
        if (!next) return;
        for (const emoji of next.emojis) {
          if (!watched.current.has(emoji.id) || emoji.status === 'PENDING')
            continue;
          watched.current.delete(emoji.id);
          if (emoji.status === 'AVAILABLE') {
            setSuccess(`Emoji :${emoji.name}: listo para usar.`);
          } else {
            setError(
              `No se pudo cargar :${emoji.name}:: ${describeEmojiRejection(emoji.rejectionReason)}.`,
            );
          }
        }
      });
    }, pollMs);
    return () => clearInterval(timer);
  }, [pendingIds, pollMs, pollTimeoutMs, reload]);
  const isFull = catalog !== null && catalog.used >= catalog.capacity;

  const chooseImage = useCallback(async () => {
    setError(null);
    try {
      const result = await pickImage();
      if (result.ok) {
        setFile(result.file);
        // El nombre del archivo sirve de sugerencia si todavía no se escribió uno.
        setName(current =>
          current !== ''
            ? current
            : result.file.fileName
                .replace(/\.[^.]+$/, '')
                .replace(/[^A-Za-z0-9_]/g, '_')
                .slice(0, 32),
        );
      } else if (PICK_ERRORS[result.reason]) {
        setError(PICK_ERRORS[result.reason]);
      }
    } catch {
      setError('No se pudo abrir el selector de imágenes.');
    }
  }, [pickImage]);

  const upload = useCallback(async () => {
    setError(null);
    setSuccess(null);
    const invalid = validateEmojiUpload(name, file, catalog);
    if (invalid || !file) {
      setError(invalid);
      return;
    }
    setIsUploading(true);
    try {
      const emoji = await repository.uploadEmoji(serverId, name, file);
      watched.current.add(emoji.id);
      setCatalog(
        current =>
          current && {
            ...current,
            emojis: [...current.emojis, emoji],
            used: current.used + 1,
          },
      );
      setName('');
      setFile(null);
      setSuccess(`Emoji :${emoji.name}: subido. Lo estamos revisando.`);
    } catch (caught) {
      setError(
        caught instanceof ServerEmojiError
          ? caught.message
          : 'No se pudo cargar el emoji. Intentá de nuevo.',
      );
    } finally {
      setIsUploading(false);
    }
  }, [catalog, file, name, repository, serverId, setCatalog]);

  const confirmDelete = useCallback(async () => {
    if (!deleteTarget) return;
    setError(null);
    setSuccess(null);
    setIsDeleting(true);
    try {
      await repository.deleteEmoji(serverId, deleteTarget.id);
      // Queda en el catálogo como no disponible: los mensajes viejos lo siguen mostrando.
      setCatalog(
        current =>
          current && {
            ...current,
            emojis: current.emojis.map(emoji =>
              emoji.id === deleteTarget.id
                ? {...emoji, available: false}
                : emoji,
            ),
            used: Math.max(0, current.used - 1),
          },
      );
      setSuccess(`Emoji :${deleteTarget.name}: eliminado.`);
      setDeleteTarget(null);
    } catch (caught) {
      setError(
        caught instanceof ServerEmojiError
          ? caught.message
          : 'No se pudo eliminar el emoji. Intentá de nuevo.',
      );
    } finally {
      setIsDeleting(false);
    }
  }, [deleteTarget, repository, serverId, setCatalog]);

  return {
    catalog,
    visible,
    isFull,
    isLoading,
    loadError,
    name,
    setName,
    file,
    clearFile: () => setFile(null),
    chooseImage,
    isUploading,
    upload,
    deleteTarget,
    requestDelete: setDeleteTarget,
    cancelDelete: () => setDeleteTarget(null),
    isDeleting,
    confirmDelete,
    error,
    success,
  };
}
