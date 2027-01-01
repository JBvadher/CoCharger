import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, beforeEach, vi } from 'vitest';
import { resetSession } from '../api/session';
import { mockApi } from './mockApi';

// jsdom has no scrolling.
window.scrollTo = vi.fn();

// Every test starts as a visitor who is not logged in; no test reaches a real server.
beforeEach(() => {
  mockApi();
});

afterEach(() => {
  cleanup();
  resetSession();
  vi.unstubAllGlobals();
});
