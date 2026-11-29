import { TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach, vi, afterEach, Mock } from 'vitest';
import { AiStreamingService } from 'app/service/ai-streaming.service';
import { KeycloakAuthenticationService } from 'app/core/auth/keycloak-authentication.service';
import { ReadableStream as NodeReadableStream } from 'stream/web';

// Helper to create a mock ReadableStream from chunks
function createMockReadableStream(chunks: string[]): ReadableStream<Uint8Array> {
  const encoder = new TextEncoder();
  let index = 0;

  // Use Node's ReadableStream for test environment, cast to avoid TS union issues
  const StreamConstructor = NodeReadableStream as unknown as typeof ReadableStream;

  return new StreamConstructor<Uint8Array>({
    pull(controller) {
      if (index < chunks.length) {
        controller.enqueue(encoder.encode(chunks[index]));
        index++;
      } else {
        controller.close();
      }
    },
  });
}

// Helper to create a mock fetch response
function createMockResponse(chunks: string[], status = 200): Response {
  return {
    ok: status >= 200 && status < 300,
    status,
    body: createMockReadableStream(chunks),
  } as unknown as Response;
}

describe('AiStreamingService', () => {
  let service: AiStreamingService;
  let mockKeycloakService: { getToken: Mock };
  let fetchSpy: Mock;
  let signal: AbortSignal;

  beforeEach(() => {
    mockKeycloakService = {
      getToken: vi.fn().mockReturnValue('mock-token'),
    };

    TestBed.configureTestingModule({
      providers: [AiStreamingService, { provide: KeycloakAuthenticationService, useValue: mockKeycloakService }],
    });

    service = TestBed.inject(AiStreamingService);
    signal = new AbortController().signal;

    // Mock global fetch
    fetchSpy = vi.fn();
    vi.stubGlobal('fetch', fetchSpy);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('generateJobApplicationDraftStream', () => {
    it('should handle multiple SSE lines in one chunk', async () => {
      const chunks = ['data:part1\ndata:part2\n\n'];
      fetchSpy.mockResolvedValue(createMockResponse(chunks));

      const onChunk = vi.fn();
      const result = await service.generateJobApplicationDraftStream('en', {} as never, onChunk, signal);

      expect(result).toBe('part1part2');
      expect(onChunk).toHaveBeenCalledTimes(2);
      expect(onChunk).toHaveBeenNthCalledWith(1, 'part1');
      expect(onChunk).toHaveBeenNthCalledWith(2, 'part1part2');
    });

    it('should buffer incomplete lines across chunk boundaries', async () => {
      const chunks = ['data:{"jobDes', 'cription":"test"}\n\n'];
      fetchSpy.mockResolvedValue(createMockResponse(chunks));

      const onChunk = vi.fn();
      const result = await service.generateJobApplicationDraftStream('en', {} as never, onChunk, signal);

      expect(result).toBe('{"jobDescription":"test"}');
      expect(onChunk).toHaveBeenCalledWith('{"jobDescription":"test"}');
    });

    it('should ignore empty lines and non-data SSE fields', async () => {
      const chunks = ['event:message\nid:123\ndata:content\nretry:5000\n\n'];
      fetchSpy.mockResolvedValue(createMockResponse(chunks));

      const onChunk = vi.fn();
      const result = await service.generateJobApplicationDraftStream('en', {} as never, onChunk, signal);

      expect(result).toBe('content');
      expect(onChunk).toHaveBeenCalledOnce();
    });

    it('should process remaining buffer content after stream ends', async () => {
      const chunks = ['data:final-content'];
      fetchSpy.mockResolvedValue(createMockResponse(chunks));

      const onChunk = vi.fn();
      const result = await service.generateJobApplicationDraftStream('en', {} as never, onChunk, signal);

      expect(result).toBe('final-content');
    });

    it('should throw error on non-ok response', async () => {
      fetchSpy.mockResolvedValue(createMockResponse([], 401));

      await expect(service.generateJobApplicationDraftStream('en', {} as never, vi.fn(), signal)).rejects.toThrow(
        'HTTP error! status: 401',
      );
    });

    it('should include Authorization header when token exists', async () => {
      const chunks = ['data:test\n\n'];
      fetchSpy.mockResolvedValue(createMockResponse(chunks));

      await service.generateJobApplicationDraftStream('en', {} as never, vi.fn(), signal);

      expect(fetchSpy).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({
          headers: expect.objectContaining({
            Authorization: 'Bearer mock-token',
          }),
        }),
      );
    });
  });
});
