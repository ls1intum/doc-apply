import { HttpHeaders, HttpResponse } from '@angular/common/http';
import { describe, expect, it } from 'vitest';

import { getDownloadFilename, isTemporaryDocumentId } from 'app/shared/util/document.util';

describe('document.util', () => {
  it('should detect temporary document ids by the shared prefix rule', () => {
    expect(isTemporaryDocumentId('temp-upload-1')).toBe(true);
    expect(isTemporaryDocumentId('persisted-1')).toBe(false);
    expect(isTemporaryDocumentId(undefined)).toBe(false);
  });

  it.each([
    [`attachment; filename="=?UTF-8?Q?x?="; filename*=UTF-8''%C5%81uk%20Doe.zip`, 'Łuk Doe.zip'],
    ['attachment; filename="report.pdf"', 'report.pdf'],
    ['attachment', 'fallback.pdf'],
  ])('should read the file name from %s', (header, expected) => {
    const response = new HttpResponse<Blob>({ headers: new HttpHeaders({ 'Content-Disposition': header }) });

    expect(getDownloadFilename(response, 'fallback.pdf')).toBe(expected);
  });
});
