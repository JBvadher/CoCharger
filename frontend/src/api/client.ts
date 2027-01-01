import { ApiError } from './errors';
import { send, sendForBlob } from './http';
import { currentAccess, refreshSession } from './session';

/**
 * Runs an API call as the signed-in user. A 401 means the access token expired or was replaced: the session
 * is refreshed once and the call repeated (the backend did nothing for the rejected one).
 */
async function asUser<T>(call: (accessToken?: string) => Promise<T>): Promise<T> {
  const used = currentAccess();
  try {
    return await call(used?.token);
  } catch (error) {
    if (!used || !(error instanceof ApiError) || error.status !== 401) throw error;

    // A parallel call may already have refreshed the token.
    if (currentAccess()?.token === used.token) await refreshSession();
    const fresh = currentAccess();
    // Another tab may have logged in as someone else: never repeat this user's request as them.
    if (fresh?.userId !== used.userId) throw error;
    return call(fresh.token);
  }
}

export function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  return asUser((accessToken) => send<T>(path, init, accessToken));
}

export function apiGet<T>(path: string): Promise<T> {
  return apiRequest<T>(path, { method: 'GET' });
}

export function apiSend<T>(method: 'POST' | 'PUT' | 'DELETE', path: string, body?: unknown): Promise<T> {
  return apiRequest<T>(path, { method, body: body === undefined ? undefined : JSON.stringify(body) });
}

/** Sends a file with its form fields. */
export function apiUpload<T>(path: string, data: FormData): Promise<T> {
  return apiRequest<T>(path, { method: 'POST', body: data });
}

/** A private file, such as a photo only its owner may see. */
export function apiBlob(path: string): Promise<Blob> {
  return asUser((accessToken) => sendForBlob(path, accessToken));
}
