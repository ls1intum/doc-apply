import { describe, expect, it } from 'vitest';

import { isTemporaryDocumentId } from 'app/shared/util/document.util';

describe('document.util', () => {
  it('should detect temporary document ids by the shared prefix rule', () => {
    expect(isTemporaryDocumentId('temp-upload-1')).toBe(true);
    expect(isTemporaryDocumentId('persisted-1')).toBe(false);
    expect(isTemporaryDocumentId(undefined)).toBe(false);
  });
});
