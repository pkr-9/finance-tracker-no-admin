import { afterEach, expect, it, vi } from 'vitest';
import { readExportResponse, saveExport } from './download';

afterEach(() => { vi.useRealTimers(); vi.unstubAllGlobals(); });
it('accepts a bounded CSV or ZIP and preserves JSON error responses', async () => {
  const csv = await readExportResponse(new Response('amount\r\n-12.50\r\n', { headers: { 'Content-Type': 'text/csv;charset=UTF-8' } }));
  expect(csv).toBeInstanceOf(Blob); expect((csv as Blob).type).toBe('text/csv');
  const zip = await readExportResponse(new Response(new Uint8Array([80, 75]), { headers: { 'Content-Type': 'application/zip' } })); expect((zip as Blob).type).toBe('application/zip');
  expect(await readExportResponse(new Response('{"code":"EXPORT_EXPIRED"}', { status: 410 }))).toEqual({ code: 'EXPORT_EXPIRED' });
});
it('rejects an unexpected type or an oversized body without creating a file', async () => {
  for (const response of [new Response('<html>Login</html>', { headers: { 'Content-Type': 'text/html' } }), new Response('large', { headers: { 'Content-Type': 'text/csv', 'Content-Length': '33554433' } }), new Response(null, { headers: { 'Content-Type': 'text/csv' } }), new Response(new Uint8Array(33554433), { headers: { 'Content-Type': 'text/csv' } })]) {
    expect(await readExportResponse(response)).toEqual({ invalidDownload: true });
  }
});
it('uses a local object URL and releases it even if the browser cannot initiate a download', () => {
  vi.useFakeTimers(); const create = vi.fn(() => 'blob:local-export'), revoke = vi.fn();
  vi.stubGlobal('URL', Object.assign(URL, { createObjectURL: create, revokeObjectURL: revoke }));
  const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (this: HTMLAnchorElement) { expect(this.href).toBe('blob:local-export'); expect(this.download).toBe('finance-export-test.csv'); });
  saveExport(new Blob(['csv'], { type: 'text/csv' }), 'test'); vi.runAllTimers(); expect(revoke).toHaveBeenCalledWith('blob:local-export');
  click.mockImplementation(() => { throw new Error('blocked'); }); expect(() => saveExport(new Blob(['zip'], { type: 'application/zip' }), 'test')).toThrow('blocked'); vi.runAllTimers(); expect(revoke).toHaveBeenCalledTimes(2);
});
