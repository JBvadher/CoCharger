import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, beforeEach, vi } from 'vitest';
import { resetSession } from '../api/session';
import { mockApi } from './mockApi';

// jsdom has no scrolling.
window.scrollTo = vi.fn();
Element.prototype.scrollIntoView = vi.fn();

// jsdom has no media queries and no modal dialogs. Tests see a phone unless they stub matchMedia.
window.matchMedia = (media) => Object.assign(new EventTarget(), { media, matches: false }) as MediaQueryList;
HTMLDialogElement.prototype.showModal = function showModal() {
  this.open = true;
};
HTMLDialogElement.prototype.close = function close() {
  this.open = false;
};

// Every test starts as a visitor who is not logged in; no test reaches a real server.
beforeEach(() => {
  mockApi();
});

afterEach(() => {
  cleanup();
  resetSession();
  vi.unstubAllGlobals();
});
