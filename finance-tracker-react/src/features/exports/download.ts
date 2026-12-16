const MAX_BYTES = 32 * 1024 * 1024;

/** Keep binary content out of Redux and refuse HTML/error pages disguised as downloads. */
export async function readExportResponse(response: Response): Promise<Blob | unknown> {
  if (!response.ok) return response.json();
  const mime = response.headers.get('Content-Type')?.split(';')[0];
  if (!['text/csv', 'application/zip'].includes(mime ?? '') || Number(response.headers.get('Content-Length')) > MAX_BYTES || !response.body) {
    await response.body?.cancel(); return { invalidDownload: true };
  }
  const reader = response.body.getReader(); const chunks: Uint8Array<ArrayBuffer>[] = []; let bytes = 0;
  try {
    for (;;) {
      const next = await reader.read(); if (next.done) break;
      bytes += next.value.byteLength;
      if (bytes > MAX_BYTES) { await reader.cancel(); return { invalidDownload: true }; }
      chunks.push(new Uint8Array(next.value));
    }
    return new Blob(chunks, { type: mime });
  } finally { reader.releaseLock(); }
}

export function saveExport(blob: Blob, id: string) {
  const url = URL.createObjectURL(blob);
  try {
    const anchor = document.createElement('a'); anchor.href = url;
    anchor.download = `finance-export-${id}.${blob.type === 'application/zip' ? 'zip' : 'csv'}`;
    anchor.click();
  } finally { setTimeout(() => URL.revokeObjectURL(url), 1000); }
}
