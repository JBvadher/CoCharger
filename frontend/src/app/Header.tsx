import { useEffect, useRef, useState } from 'react';
import { Link, NavLink, useLocation } from 'react-router';
import { useSession } from '../api/session';
import LogoutButton from '../features/auth/LogoutButton';
import styles from './Header.module.css';
import Logo from './Logo';

const NAV_LINKS = [
  { to: '/chargers', label: 'Find chargers' },
  { to: '/how-it-works', label: 'How it works' },
  { to: '/become-a-host', label: 'Become a host' },
  { to: '/faq', label: 'FAQ' },
];

export default function Header() {
  const [open, setOpen] = useState(false);
  const toggleRef = useRef<HTMLButtonElement>(null);
  const { key } = useLocation();
  const { status } = useSession();

  useEffect(() => setOpen(false), [key]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== 'Escape') return;
      setOpen(false);
      toggleRef.current?.focus();
    };
    document.addEventListener('keydown', onKeyDown);
    return () => document.removeEventListener('keydown', onKeyDown);
  }, [open]);

  return (
    <header className={styles.header}>
      <div className={`container ${styles.bar}`}>
        <Logo />
        <button
          ref={toggleRef}
          type="button"
          className={styles.toggle}
          aria-expanded={open}
          aria-controls="site-menu"
          onClick={() => setOpen((value) => !value)}
        >
          {open ? 'Close' : 'Menu'}
        </button>
        <div id="site-menu" className={`${styles.menu} ${open ? styles.open : ''}`}>
          <nav aria-label="Main">
            <ul className={styles.links}>
              {NAV_LINKS.map((link) => (
                <li key={link.to}>
                  <NavLink to={link.to} className={styles.link}>
                    {link.label}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
          <div className={styles.account}>
            {status === 'authenticated' && (
              <>
                <NavLink to="/account/profile" className={styles.link}>
                  My account
                </NavLink>
                <LogoutButton />
              </>
            )}
            {(status === 'anonymous' || status === 'unavailable') && (
              <>
                <NavLink to="/login" className={styles.link}>
                  Log in
                </NavLink>
                <Link to="/register" className="button">
                  Sign up
                </Link>
              </>
            )}
          </div>
        </div>
      </div>
    </header>
  );
}
