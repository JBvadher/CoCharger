import { useSyncExternalStore } from 'react';
import { ApiError } from './errors';
import { send } from './http';

/**
 * The login session (docs/architecture.md §5). The access token lives only in this module's memory.
 * The refresh token is an HttpOnly cookie that scripts cannot read; the browser sends it to
 * /api/v1/auth/* only, and the backend checks SameSite and Origin there, so no CSRF token is needed.
 */
export type Role = 'DRIVER' | 'HOST' | 'ADMIN';

export interface SessionUser {
  id: number;
  email: string;
  status: string;
  emailVerified: boolean;
  roles: Role[];
}

export interface AuthTokenResponse {
  accessToken: string;
  user: SessionUser;
}

export type SessionEnd = 'logout' | 'expired' | 'suspended';

export type Session =
  | { status: 'loading' }
  /** The server could not say whether there is a session. */
  | { status: 'unavailable' }
  | { status: 'anonymous'; ended?: SessionEnd }
  | { status: 'authenticated'; user: SessionUser };

const AUTH_TIMEOUT_MS = 20_000;
const LOCK_NAME = 'evshare-auth';
const LOGGED_OUT = 'logged-out';

let session: Session = { status: 'loading' };
let accessToken: string | null = null;
let refreshing: Promise<void> | null = null;
let queue: Promise<unknown> = Promise.resolve();
const listeners = new Set<() => void>();

const channel = typeof BroadcastChannel === 'undefined' ? null : new BroadcastChannel(LOCK_NAME);
channel?.addEventListener('message', (event) => {
  if (event.data === LOGGED_OUT && session.status === 'authenticated') endSession('logout');
});

function update(next: Session, token: string | null) {
  session = next;
  accessToken = token;
  listeners.forEach((listener) => listener());
}

function endSession(ended?: SessionEnd) {
  update({ status: 'anonymous', ended }, null);
}

/** Starts or continues the session with a token response (login, refresh, password change). */
export function acceptTokens({ accessToken: token, user }: AuthTokenResponse) {
  update({ status: 'authenticated', user }, token);
}

export function currentAccess(): { token: string; userId: number } | null {
  return session.status === 'authenticated' && accessToken ? { token: accessToken, userId: session.user.id } : null;
}

/**
 * Runs calls that read or replace the refresh cookie one at a time, across all tabs. Each refresh
 * token works once, and presenting a used one ends the session, so two tabs must not refresh
 * together. Web Locks need HTTPS or localhost; elsewhere only this tab is kept in order.
 */
function exclusive<T>(task: () => Promise<T>): Promise<T> {
  if (navigator.locks) return navigator.locks.request(LOCK_NAME, task) as Promise<T>;
  const result = queue.then(task);
  queue = result.catch(() => undefined);
  return result;
}

function authPost<T>(path: string, body?: unknown): Promise<T> {
  return send<T>(`/auth/${path}`, {
    method: 'POST',
    body: body === undefined ? undefined : JSON.stringify(body),
    // A reload must not cut off the answer: its Set-Cookie replaces a refresh token that is already used up.
    keepalive: true,
    signal: AbortSignal.timeout(AUTH_TIMEOUT_MS),
  });
}

async function refresh() {
  try {
    acceptTokens(await authPost<AuthTokenResponse>('refresh'));
  } catch (error) {
    const suspended = error instanceof ApiError && error.code === 'ACCOUNT_SUSPENDED';
    if (suspended) {
      endSession('suspended');
    } else if (error instanceof ApiError && error.status === 401) {
      // Without a session on this page, a 401 only means a visitor who is not logged in.
      endSession(session.status === 'authenticated' ? 'expired' : undefined);
    } else {
      throw error; // Connection or server trouble does not end the session.
    }
  }
}

/** Gets a new access token from the refresh cookie. Parallel callers share one request. */
export function refreshSession(): Promise<void> {
  refreshing ??= exclusive(refresh).finally(() => {
    refreshing = null;
  });
  return refreshing;
}

/** Picks up an existing session when the page loads, or after the server was unavailable. */
export async function restoreSession() {
  update({ status: 'loading' }, null);
  try {
    await refreshSession();
  } catch {
    update({ status: 'unavailable' }, null);
  }
}

export async function login(email: string, password: string) {
  await exclusive(async () => acceptTokens(await authPost<AuthTokenResponse>('login', { email, password })));
}

export interface Registration {
  fullName: string;
  email: string;
  password: string;
  acceptTerms: boolean;
}

/** Creates the account. It does not log in. */
export function register(registration: Registration): Promise<SessionUser> {
  return authPost<SessionUser>('register', registration);
}

/** Only the server can remove the cookie, so when this call fails the user is still logged in. */
export async function logout() {
  await exclusive(() => authPost<void>('logout'));
  endSession('logout');
  channel?.postMessage(LOGGED_OUT);
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function useSession(): Session {
  return useSyncExternalStore(subscribe, () => session);
}

/** Back to the state of a freshly loaded page. Only for tests. */
export function resetSession() {
  refreshing = null;
  queue = Promise.resolve();
  update({ status: 'loading' }, null);
}
