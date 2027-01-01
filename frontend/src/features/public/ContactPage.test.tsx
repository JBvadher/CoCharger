import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import ContactPage from './ContactPage';

describe('ContactPage', () => {
  afterEach(() => vi.unstubAllEnvs());

  it('points to the FAQ when no support address is configured', () => {
    vi.stubEnv('VITE_SUPPORT_EMAIL', '');
    render(<ContactPage />, { wrapper: MemoryRouter });
    expect(screen.getByRole('link', { name: 'Read the FAQ' })).toHaveAttribute('href', '/faq');
    expect(screen.queryByLabelText('Message')).not.toBeInTheDocument();
  });

  it('shows the address and requires a message when configured', async () => {
    vi.stubEnv('VITE_SUPPORT_EMAIL', 'help@example.com');
    render(<ContactPage />, { wrapper: MemoryRouter });
    expect(screen.getByRole('link', { name: 'help@example.com' })).toHaveAttribute('href', 'mailto:help@example.com');
    await userEvent.click(screen.getByRole('button', { name: 'Open in my email app' }));
    expect(screen.getByLabelText('Message')).toHaveAccessibleDescription(/Write a message first/);
  });
});
