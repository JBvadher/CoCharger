import { ApiError, type ApiErrorBody } from './errors';

export const API_BASE_URL = (import.meta.env.VITE_API_BASE_URL || '/api/v1').replace(/\/$/, '');

function isApiErrorBody(value: unknown): value is ApiErrorBody {
  return (
    typeof value === 'object' &&
    value !== null &&
    typeof (value as ApiErrorBody).code === 'string' &&
    typeof (value as ApiErrorBody).message === 'string'
  );
}

async function parseError(response: Response): Promise<ApiError> {
  let body: unknown = null;
  try {
    body = await response.json();
  } catch {
    // Non-JSON error (e.g. proxy error page); fall through to a generic error.
  }
  if (isApiErrorBody(body)) {
    return new ApiError(response.status, { ...body, fieldErrors: body.fieldErrors ?? [] });
  }
  return new ApiError(response.status, {
    code: response.status >= 500 ? 'INTERNAL_ERROR' : 'HTTP_ERROR',
    message: `Request failed with status ${response.status}.`,
    fieldErrors: [],
    requestId: response.headers.get('X-Request-Id') ?? undefined,
  });
}

async function request(path: string, init: RequestInit, accessToken?: string): Promise<Response> {
  const headers = new Headers(init.headers);
  if (!headers.has('Accept')) headers.set('Accept', 'application/json');
  if (init.body !== undefined && !(init.body instanceof FormData) && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json');
  }
  if (accessToken) headers.set('Authorization', `Bearer ${accessToken}`);

  let response: Response;
  try {
    response = await fetch(`${API_BASE_URL}${path}`, { ...init, headers, credentials: 'same-origin' });
  } catch {
    throw new ApiError(0, { code: 'NETWORK_ERROR', message: 'The server could not be reached.', fieldErrors: [] });
  }
  if (!response.ok) {
    throw await parseError(response);
  }
  return response;
}

/** One HTTP call to the API, without session handling. Every failure is an ApiError. */
export async function send<T>(path: string, init: RequestInit = {}, accessToken?: string): Promise<T> {
  const response = await request(path, init, accessToken);
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

/** As `send`, for a file. */
export async function sendForBlob(path: string, accessToken?: string): Promise<Blob> {
  return (await request(path, { headers: { Accept: '*/*' } }, accessToken)).blob();
}
