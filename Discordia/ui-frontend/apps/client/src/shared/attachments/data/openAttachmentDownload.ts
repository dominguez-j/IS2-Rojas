/** FS firma Content-Disposition: attachment para descargar desde GCS en la misma pestaña. */
export async function openAttachmentDownload(url: string): Promise<void> {
  const link = document.createElement('a');
  link.href = url;
  link.rel = 'noreferrer';
  document.body.appendChild(link);
  try {
    link.click();
  } finally {
    link.remove();
  }
}
