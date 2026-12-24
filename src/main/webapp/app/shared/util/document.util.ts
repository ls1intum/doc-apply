import { HttpResponse } from '@angular/common/http';

/** Prefix used for client-side placeholder document ids. */
const TEMP_DOCUMENT_ID_PREFIX = 'temp-';

/** Returns whether the id belongs to a temporary client-side document placeholder. */
export function isTemporaryDocumentId(id: string | undefined): boolean {
  return id?.startsWith(TEMP_DOCUMENT_ID_PREFIX) ?? false;
}

/** Creates a temporary client-side document id for deferred uploads. */
export function createTemporaryDocumentId(): string {
  return `${TEMP_DOCUMENT_ID_PREFIX}${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

/**
 * Reads the file name of a download from its Content-Disposition header. The encoded form is preferred, because
 * only that one carries characters outside ASCII.
 *
 * @param response the answer that holds the file
 * @param fallback the name to use when the header has none
 * @returns the name to save the file under
 */
export function getDownloadFilename(response: HttpResponse<unknown>, fallback: string): string;
export function getDownloadFilename(response: HttpResponse<unknown>): string | undefined;
export function getDownloadFilename(response: HttpResponse<unknown>, fallback?: string): string | undefined {
  const header = response.headers.get('Content-Disposition') ?? '';
  const encoded = /filename\*=UTF-8''([^;]+)/i.exec(header)?.[1];
  if (encoded !== undefined) {
    return decodeURIComponent(encoded);
  }
  return /filename="?([^";]+)"?/.exec(header)?.[1] ?? fallback;
}
