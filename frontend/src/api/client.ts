import { ApiError } from './errors';
import { send } from './http';
import { currentAccess, refreshSession } from './session';

/**
 * API call as the signed-in user. A 401 means the access token expired or was replaced: the session
 * is refreshed once and the call repeated (the backend did nothing for the rejected one).
 */
export async function apiRequest<T>(path: string, init: RequestInit = {}): Promise<T> {
  const used = currentAccess();
  try {
    return await send<T>(path, init, used?.token);
  } catch (error) {
    if (!used || !(error instanceof ApiError) || error.status !== 401) throw error;

    // A parallel call may already have refreshed the token.
    if (currentAccess()?.token === used.token) await refreshSession();
    const fresh = currentAccess();
    // Another tab may have logged in as someone else: never repeat this user's request as them.
    if (fresh?.userId !== used.userId) throw error;
    return send<T>(path, init, fresh.token);
  }
}

export function apiGet<T>(path: string): Promise<T> {
  return apiRequest<T>(path, { method: 'GET' });
}

export function apiSend<T>(method: 'POST' | 'PUT' | 'DELETE', path: string, body?: unknown): Promise<T> {
  return apiRequest<T>(path, { method, body: body === undefined ? undefined : JSON.stringify(body) });
}
