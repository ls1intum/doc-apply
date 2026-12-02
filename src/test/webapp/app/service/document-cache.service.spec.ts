import { TestBed } from '@angular/core/testing';
import { DomSanitizer, SafeResourceUrl } from '@angular/platform-browser';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { DocumentCacheService } from 'app/service/document-cache.service';

const mockDomSanitizer = {
  bypassSecurityTrustResourceUrl: vi.fn((url: string) => `safe:${url}` as SafeResourceUrl),
};

const mockCreateObjectURL = vi.fn();
const mockRevokeObjectURL = vi.fn();

const originalURL = global.URL;

describe('DocumentCacheService', () => {
  let service: DocumentCacheService;
  let mockBlob: Blob;

  beforeEach(async () => {
    global.URL = class extends originalURL {
      static createObjectURL = mockCreateObjectURL;
      static revokeObjectURL = mockRevokeObjectURL;
    } as typeof URL;

    mockCreateObjectURL.mockReturnValue('blob:mock-url-123');

    await TestBed.configureTestingModule({
      providers: [DocumentCacheService, { provide: DomSanitizer, useValue: mockDomSanitizer }],
    }).compileComponents();

    service = TestBed.inject(DocumentCacheService);
    mockBlob = new Blob(['test content'], { type: 'application/pdf' });
  });

  afterEach(() => {
    vi.clearAllMocks();
    global.URL = originalURL;
  });

  it('should replace existing document with same ID', () => {
    const documentId = 'doc-123';
    mockCreateObjectURL.mockReturnValueOnce('blob:url-1').mockReturnValueOnce('blob:url-2');

    service.set(documentId, mockBlob);
    expect(mockRevokeObjectURL).not.toHaveBeenCalled();

    const safeUrl2 = service.set(documentId, mockBlob);

    expect(mockRevokeObjectURL).toHaveBeenCalledWith('blob:url-1');
    expect(safeUrl2).toBe('safe:blob:url-2#toolbar=0&navpanes=0');

    const retrieved = service.get(documentId);
    expect(retrieved).toBe(safeUrl2);
  });

  it('should enforce max size limit and evict oldest entry', () => {
    const maxSize = 3;
    (service as unknown as { maxSize: number }).maxSize = maxSize;

    const documentIds = ['doc-1', 'doc-2', 'doc-3', 'doc-4'];
    const mockUrls = ['blob:url-1', 'blob:url-2', 'blob:url-3', 'blob:url-4'];

    mockUrls.forEach(url => mockCreateObjectURL.mockReturnValueOnce(url));

    documentIds.slice(0, 3).forEach((id, index) => {
      service.set(id, mockBlob);
    });

    service.set(documentIds[3], mockBlob);

    expect(mockRevokeObjectURL).toHaveBeenCalledWith('blob:url-1');

    expect(service.get('doc-1')).toBeUndefined();

    expect(service.get('doc-2')).toBeDefined();
    expect(service.get('doc-3')).toBeDefined();
    expect(service.get('doc-4')).toBeDefined();
  });

  it('should clear all documents and revoke their URLs', () => {
    const doc1 = 'doc-1';
    const doc2 = 'doc-2';

    mockCreateObjectURL.mockReturnValueOnce('blob:url-1').mockReturnValueOnce('blob:url-2');

    service.set(doc1, mockBlob);
    service.set(doc2, mockBlob);

    expect(service.get(doc1)).toBeDefined();
    expect(service.get(doc2)).toBeDefined();

    service.clear();

    expect(service.get(doc1)).toBeUndefined();
    expect(service.get(doc2)).toBeUndefined();

    expect(mockRevokeObjectURL).toHaveBeenCalledWith('blob:url-1');
    expect(mockRevokeObjectURL).toHaveBeenCalledWith('blob:url-2');
  });
});
