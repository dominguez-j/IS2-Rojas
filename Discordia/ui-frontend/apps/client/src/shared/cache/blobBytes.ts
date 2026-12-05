/** Lectura compatible con Blob web y con el Blob de React Native. */
export async function blobBytes(blob: Blob): Promise<Uint8Array> {
  if (typeof blob.arrayBuffer === 'function') {
    return new Uint8Array(await blob.arrayBuffer());
  }
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () =>
      reject(reader.error ?? new Error('No se pudo leer la imagen.'));
    reader.onabort = () => reject(new Error('Lectura de imagen cancelada.'));
    reader.onload = () => {
      if (reader.result instanceof ArrayBuffer)
        resolve(new Uint8Array(reader.result));
      else reject(new Error('Resultado de imagen inválido.'));
    };
    reader.readAsArrayBuffer(blob);
  });
}
