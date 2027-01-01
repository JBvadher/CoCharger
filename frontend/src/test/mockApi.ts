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

/** One listing in the shape of GET /chargers. */
export const charger = {
  id: 1,
  name: 'Driveway wall box',
  area: 'Indiranagar',
  city: 'Bengaluru',
  approximateLocation: { latitude: 12.9743, longitude: 77.6396, radiusMeters: 500 },
  chargerType: 'AC',
  connectorTypes: ['TYPE_2'],
  powerKw: 7.4,
  pricing: { currency: 'INR', hourlyRate: 80 },
  reviewCount: 0,
};

export const chargerPage = (items: object[], extra: object = {}) =>
  json(200, { items, page: 0, size: 12, totalItems: items.length, totalPages: items.length ? 1 : 0, ...extra });

/**
 * Replaces fetch. Keys look like "GET /profile"; a handler without query also answers the same path
 * with one. Defaults: no session cookie, one profile, one charger, no vehicles and bookings.
 * Returns the calls made, in order.
 */
export function mockApi(handlers: Record<string, Handler> = {}): Call[] {
  const calls: Call[] = [];
  const all: Record<string, Handler> = {
    'POST /auth/refresh': () => apiError(401, 'UNAUTHENTICATED'),
    'GET /profile': () => json(200, profile),
    'GET /vehicles': () => json(200, []),
    'GET /bookings': () => json(200, { items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 }),
    'GET /chargers': () => chargerPage([charger]),
    'GET /public/connector-types': () =>
      json(200, [
        { code: 'TYPE_2', name: 'Type 2 (Mennekes)', currentType: 'AC' },
        { code: 'CCS2', name: 'CCS Combo 2', currentType: 'DC' },
      ]),
    'GET /public/amenities': () => json(200, [{ code: 'CCTV', name: 'CCTV / security camera' }]),
    ...handlers,
  };
  vi.stubGlobal('fetch', async (url: string, init: RequestInit = {}) => {
    const call: Call = {
      key: `${init.method ?? 'GET'} ${url.replace('/api/v1', '')}`,
      authorization: new Headers(init.headers).get('Authorization'),
      body:
        init.body instanceof FormData
          ? Object.fromEntries(init.body)
          : init.body
            ? JSON.parse(String(init.body))
            : undefined,
    };
    calls.push(call);
    const handler = all[call.key] ?? all[call.key.split('?')[0]!];
    if (!handler) throw new TypeError(`No mock for ${call.key}`);
    return handler(call);
  });
  return calls;
}
