import {useEffect, useRef, useState} from 'react';
import {getDocumentAsync, type DocumentPickerAsset} from 'expo-document-picker';

export const MAX_ATTACHMENT_SIZE_BYTES = 30_000_000;

type Selection = {
  file: DocumentPickerAsset;
  problems: string[] | null;
};

export function validateAttachment(
  file: Pick<DocumentPickerAsset, 'name' | 'size'>,
) {
  const problems: string[] = [];
  const name = file.name.trim();
  if (
    !name ||
    [...name].length > 255 ||
    /[\\/]/u.test(name) ||
    [...name].some(character => {
      const code = character.codePointAt(0) ?? 0;
      return code < 32 || (code >= 127 && code <= 159);
    })
  ) {
    problems.push('El nombre del archivo no es válido.');
  }
  if (
    file.size === undefined ||
    !Number.isSafeInteger(file.size) ||
    file.size < 0
  ) {
    problems.push('No se pudo verificar el tamaño del archivo.');
  } else if (file.size === 0) {
    problems.push('El archivo está vacío.');
  } else if (file.size > MAX_ATTACHMENT_SIZE_BYTES) {
    problems.push('El archivo debe pesar como máximo 30 MB.');
  }
  return problems;
}

export function useAttachmentPicker() {
  const [selection, setSelection] = useState<Selection | null>(null);
  const [pickerError, setPickerError] = useState<string | null>(null);
  const picking = useRef(false);
  const active = useRef(true);

  useEffect(() => {
    active.current = true;
    return () => {
      active.current = false;
    };
  }, []);

  useEffect(() => {
    if (!selection || selection.problems !== null) return;
    const timer = setTimeout(() => {
      const problems = validateAttachment(selection.file);
      setSelection(current =>
        current === selection ? {...selection, problems} : current,
      );
    }, 0);
    return () => clearTimeout(timer);
  }, [selection]);

  const pickFile = async () => {
    if (picking.current) return;
    picking.current = true;
    setPickerError(null);
    try {
      const result = await getDocumentAsync({
        type: '*/*',
        multiple: false,
        copyToCacheDirectory: true,
        base64: false,
      });
      if (result.canceled) return;
      const file = result.assets[0];
      if (!file) return;
      // Expo crea una URL temporal en web. La transferencia usa el File original.
      if (file.file && file.uri.startsWith('blob:')) {
        URL.revokeObjectURL(file.uri);
      }
      if (active.current) setSelection({file, problems: null});
    } catch {
      if (active.current)
        setPickerError('No se pudo abrir el selector de archivos.');
    } finally {
      picking.current = false;
    }
  };

  const removeFile = () => {
    setSelection(null);
    setPickerError(null);
  };

  return {selection, pickerError, pickFile, removeFile};
}
