import { vi } from 'vitest';
import type { Role } from '../api/session';

export interface Call {
  key: string;
  authorization: string | null;
  body: unknown;
}

type Handler = (call: Call) => Response | Promise<Response>;

export function json(status: number, body: unknown) {
  return new Response(status === 204 ? null : JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  });
}

export function apiError(status: number, code: string, extra: object = {}) {
  return json(status, { code, message: `Message for ${code}.`, fieldErrors: [], ...extra });
}

export function tokens(accessToken = 'token-1', { id = 7, roles = ['DRIVER'] as Role[] } = {}) {
  return json(200, {
    accessToken,
    tokenType: 'Bearer',
    expiresIn: 900,
    user: { id, email: `user${id}@example.com`, status: 'ACTIVE', emailVerified: true, roles },
  });
}

export const profile = {
  userId: 7,
  email: 'user7@example.com',
  fullName: 'Asha Rao',
  phone: null,
  phoneVerified: false,
  city: 'Pune',
};

/**
 * Replaces fetch. Keys look like "GET /profile". Defaults: no session cookie, one profile.
 * Returns the calls made, in order.
 */
export function mockApi(handlers: Record<string, Handler> = {}): Call[] {
  const calls: Call[] = [];
  const all: Record<string, Handler> = {
    'POST /auth/refresh': () => apiError(401, 'UNAUTHENTICATED'),
    'GET /profile': () => json(200, profile),
    ...handlers,
  };
  vi.stubGlobal('fetch', async (url: string, init: RequestInit = {}) => {
    const call: Call = {
      key: `${init.method ?? 'GET'} ${url.replace('/api/v1', '')}`,
      authorization: new Headers(init.headers).get('Authorization'),
      body: init.body ? JSON.parse(String(init.body)) : undefined,
    };
    calls.push(call);
    const handler = all[call.key];
    if (!handler) throw new TypeError(`No mock for ${call.key}`);
    return handler(call);
  });
  return calls;
}
