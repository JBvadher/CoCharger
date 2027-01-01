import { useEffect, useRef } from 'react';
import { useLocation, useNavigationType } from 'react-router';
import Footer from './Footer';
import Header from './Header';
import AppRoutes from './routes';

export default function App() {
  const { pathname } = useLocation();
  const navigationType = useNavigationType();
  const mainRef = useRef<HTMLElement>(null);
  const previousPath = useRef(pathname);

  // After an in-app page change, start at the top and move focus to the new page.
  // Back/forward is left alone so the browser can restore the scroll position.
  useEffect(() => {
    if (previousPath.current === pathname) return;
    previousPath.current = pathname;
    mainRef.current?.focus({ preventScroll: true });
    if (navigationType !== 'POP') window.scrollTo(0, 0);
  }, [pathname, navigationType]);

  return (
    <>
      <a href="#main" className="skip-link">
        Skip to content
      </a>
      <Header />
      <main id="main" ref={mainRef} tabIndex={-1}>
        <AppRoutes />
      </main>
      <Footer />
    </>
  );
}
