import { afterEach, describe, expect, it, vi } from 'vitest';
import { apiGet } from './client';
import { ApiError } from './errors';

function jsonResponse(status: number, body: unknown, headers: Record<string, string> = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', ...headers },
  });
}

describe('api client', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('prefixes the API base URL and returns the JSON body', async () => {
    const fetchMock = vi.fn().mockResolvedValue(jsonResponse(200, { status: 'UP' }));
    vi.stubGlobal('fetch', fetchMock);

    await expect(apiGet('/health')).resolves.toEqual({ status: 'UP' });
    expect(fetchMock).toHaveBeenCalledWith('/api/v1/health', expect.objectContaining({ method: 'GET' }));
  });

  it('parses the standard error body into an ApiError', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(
        jsonResponse(400, {
          code: 'VALIDATION_FAILED',
          message: 'Some fields are invalid.',
          fieldErrors: [{ field: 'email', code: 'REQUIRED', message: 'Email is required.' }],
          requestId: 'abc123',
          timestamp: '2026-12-06T10:30:00Z',
        }),
      ),
    );

    const error = await apiGet('/anything').catch((e: unknown) => e);
    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({
      status: 400,
      code: 'VALIDATION_FAILED',
      requestId: 'abc123',
      fieldErrors: [{ field: 'email', code: 'REQUIRED', message: 'Email is required.' }],
    });
  });

  it('produces a generic ApiError for non-JSON failures', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(new Response('Bad gateway', { status: 502, headers: { 'X-Request-Id': 'r1' } })),
    );

    const error = await apiGet('/anything').catch((e: unknown) => e);
    expect(error).toMatchObject({ status: 502, code: 'INTERNAL_ERROR', requestId: 'r1', fieldErrors: [] });
  });
});
