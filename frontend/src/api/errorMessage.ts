import { ApiError } from './errors';

function wait(error: ApiError): string {
  const seconds = Number(error.details?.retryAfterSeconds);
  if (!(seconds > 0)) return 'in a minute';
  const minutes = Math.ceil(seconds / 60);
  return minutes === 1 ? 'in 1 minute' : `in ${minutes} minutes`;
}

/** What to tell the user about a failed call. */
export function errorMessage(error: unknown): string {
  if (!(error instanceof ApiError)) return 'Something went wrong. Reload the page and try again.';
  if (error.code === 'NETWORK_ERROR') return 'We can’t reach EVShare. Check your connection and try again.';
  if (error.code === 'LOGIN_LOCKED') return `Too many failed attempts. Try again ${wait(error)}.`;
  if (error.code === 'RATE_LIMITED') return 'Too many attempts. Wait a minute and try again.';
  if (error.code === 'INTERNAL_ERROR' || error.code === 'HTTP_ERROR') {
    const reference = error.requestId ? ` If it keeps happening, quote reference ${error.requestId}.` : '';
    return `Something went wrong on our side. Try again in a moment.${reference}`;
  }
  return error.message;
}
