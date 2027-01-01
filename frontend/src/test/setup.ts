import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterEach, beforeEach, vi } from 'vitest';
import { resetSession } from '../api/session';
import { mockApi } from './mockApi';

// jsdom has no scrolling.
window.scrollTo = vi.fn();
Element.prototype.scrollIntoView = vi.fn();
Element.prototype.scrollTo = vi.fn();

// jsdom has no media queries and no modal dialogs. Tests see a phone unless they stub matchMedia.
window.matchMedia = (media) => Object.assign(new EventTarget(), { media, matches: false }) as MediaQueryList;
HTMLDialogElement.prototype.showModal = function showModal() {
  this.open = true;
};
HTMLDialogElement.prototype.close = function close() {
  this.open = false;
};

// user-event puts chosen files on the input's `files`, where jsdom's FormData does not look.
const JsdomFormData = window.FormData;
globalThis.FormData = class extends JsdomFormData {
  constructor(form?: HTMLFormElement) {
    super(form);
    for (const input of form?.querySelectorAll<HTMLInputElement>('input[type=file]') ?? []) {
      if (input.files?.[0]) this.set(input.name, input.files[0]);
    }
  }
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
