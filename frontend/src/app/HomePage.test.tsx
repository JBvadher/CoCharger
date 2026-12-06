import { render, screen } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import HomePage from './HomePage';

describe('HomePage', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('shows backend status UP when the health check succeeds', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(new Response(JSON.stringify({ status: 'UP' }), { status: 200 })),
    );
    render(<HomePage />);
    expect(await screen.findByText('Backend: UP')).toBeInTheDocument();
  });

  it('shows an unavailable message when the backend cannot be reached', async () => {
    vi.stubGlobal('fetch', vi.fn().mockRejectedValue(new TypeError('Failed to fetch')));
    render(<HomePage />);
    expect(await screen.findByText(/Backend: unavailable/)).toBeInTheDocument();
  });
});
