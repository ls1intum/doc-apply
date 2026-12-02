import { TestBed } from '@angular/core/testing';
import { describe, it, expect, beforeEach, vi, afterEach, Mock } from 'vitest';
import { AiStreamingService } from 'app/service/ai-streaming.service';
import { KeycloakAuthenticationService } from 'app/core/auth/keycloak-authentication.service';
import { ReadableStream as NodeReadableStream } from 'stream/web';

/**
 * Creates a readable stream that emits the given chunks as encoded bytes.
 *
 * @param chunks the text chunks to emit in order
 * @returns the stream, built on Node's ReadableStream because the test environment lacks the browser one
 */
function createMockReadableStream(chunks: string[]): ReadableStream<Uint8Array> {
  const encoder = new TextEncoder();
  let index = 0;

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

/**
 * Creates a fetch response whose body streams the given chunks.
 *
 * @param chunks the text chunks of the body
 * @param status the HTTP status of the response
 * @returns the response
 */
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

    fetchSpy = vi.fn();
    vi.stubGlobal('fetch', fetchSpy);
  });

  afterEach(() => {
    vi.restoreAllMocks();
  });

  describe('generateJobApplicationDraftStream', () => {
    it('should send the bearer token and accumulate only the data lines of one chunk', async () => {
      const chunks = ['event:message\ndata:part1\nid:123\ndata:part2\nretry:5000\n\n'];
      fetchSpy.mockResolvedValue(createMockResponse(chunks));

      const onChunk = vi.fn();
      const result = await service.generateJobApplicationDraftStream('en', {} as never, onChunk, signal);

      expect(result).toBe('part1part2');
      expect(onChunk).toHaveBeenCalledTimes(2);
      expect(onChunk).toHaveBeenNthCalledWith(1, 'part1');
      expect(onChunk).toHaveBeenNthCalledWith(2, 'part1part2');
      expect(fetchSpy).toHaveBeenCalledWith(
        expect.any(String),
        expect.objectContaining({ headers: expect.objectContaining({ Authorization: 'Bearer mock-token' }) }),
      );
    });

    it('should buffer incomplete lines across chunk boundaries', async () => {
      const chunks = ['data:{"jobDes', 'cription":"test"}\n\n'];
      fetchSpy.mockResolvedValue(createMockResponse(chunks));

      const onChunk = vi.fn();
      const result = await service.generateJobApplicationDraftStream('en', {} as never, onChunk, signal);

      expect(result).toBe('{"jobDescription":"test"}');
      expect(onChunk).toHaveBeenCalledWith('{"jobDescription":"test"}');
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
  });
});
