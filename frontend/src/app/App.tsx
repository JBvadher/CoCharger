import { useEffect, useRef } from 'react';
import { useLocation, useNavigationType } from 'react-router';
import { restoreSession } from '../api/session';
import AppRoutes from './routes';

export default function App() {
  const { pathname } = useLocation();
  const navigationType = useNavigationType();
  const previousPath = useRef(pathname);

  useEffect(() => {
    void restoreSession();
  }, []);

  // After an in-app page change, start at the top and move focus to the new page.
  // Back/forward is left alone so the browser can restore the scroll position.
  useEffect(() => {
    if (previousPath.current === pathname) return;
    previousPath.current = pathname;
    document.getElementById('main')?.focus({ preventScroll: true });
    if (navigationType !== 'POP') window.scrollTo(0, 0);
  }, [pathname, navigationType]);

  return (
    <>
      <a href="#main" className="skip-link">
        Skip to content
      </a>
      <AppRoutes />
    </>
  );
}
