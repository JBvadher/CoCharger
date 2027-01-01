import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import App from './App';

function renderAt(path: string) {
  return render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  );
}

describe('public site', () => {
  it.each([
    ['/', 'Book a neighbour’s EV charger by the hour', 'EVShare | Book an EV charger near you'],
    ['/chargers', 'Find a charger', 'Find chargers | EVShare'],
    ['/become-a-host', 'Share your charger, keep control of it', 'Become a host | EVShare'],
    ['/how-it-works', 'How EVShare works', 'How it works | EVShare'],
    ['/about', 'More places to charge, already built', 'About | EVShare'],
    ['/contact', 'Contact us', 'Contact | EVShare'],
    ['/faq', 'Questions and answers', 'FAQ | EVShare'],
    ['/login', 'Log in', 'Log in | EVShare'],
    ['/register', 'Create your account', 'Sign up | EVShare'],
    ['/nope', 'Page not found', 'Page not found | EVShare'],
  ])('renders %s with its heading and document title', (path, heading, title) => {
    renderAt(path);
    expect(screen.getByRole('heading', { level: 1, name: heading })).toBeInTheDocument();
    expect(document.title).toBe(title);
  });

  it('only links to pages that exist', () => {
    renderAt('/');
    const paths = new Set(screen.getAllByRole('link').map((link) => link.getAttribute('href')!));
    paths.delete('#main');
    expect(paths.size).toBeGreaterThan(8);
    for (const path of paths) {
      const { unmount } = renderAt(path);
      expect(screen.queryByRole('heading', { name: 'Page not found' }), path).not.toBeInTheDocument();
      unmount();
    }
  });

  it('opens the menu, closes it with Escape and after navigating, and focuses the new page', async () => {
    const user = userEvent.setup();
    renderAt('/');
    const toggle = screen.getByRole('button', { name: 'Menu' });

    await user.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    await user.keyboard('{Escape}');
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(toggle).toHaveFocus();

    await user.click(toggle);
    await user.click(within(screen.getByRole('navigation', { name: 'Main' })).getByRole('link', { name: 'FAQ' }));
    expect(screen.getByRole('heading', { name: 'Questions and answers' })).toBeInTheDocument();
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    expect(screen.getByRole('main')).toHaveFocus();
  });

  it('carries the home page search to Find chargers', async () => {
    const user = userEvent.setup();
    renderAt('/');
    await user.type(screen.getByLabelText('Where do you want to charge?'), 'Pune{Enter}');
    expect(await screen.findByRole('heading', { name: '1 charger for “Pune”' })).toBeInTheDocument();
    expect(screen.getByLabelText('City, area or PIN code')).toHaveValue('Pune');
  });
});
