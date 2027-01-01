import '@testing-library/jest-dom/vitest';
import { vi } from 'vitest';

// jsdom has no scrolling.
window.scrollTo = vi.fn();
