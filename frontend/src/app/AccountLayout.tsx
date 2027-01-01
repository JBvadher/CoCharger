import { Link, NavLink, Outlet, useOutletContext } from 'react-router';
import type { SessionUser } from '../api/session';
import LogoutButton from '../features/auth/LogoutButton';
import styles from './AccountLayout.module.css';
import Logo from './Logo';

const LINKS = [
  { to: '/account/profile', label: 'Profile' },
  { to: '/account/addresses', label: 'Addresses' },
  { to: '/account/password', label: 'Password' },
];

/** Frame of the signed-in pages. */
export default function AccountLayout() {
  const user = useOutletContext<SessionUser>();

  return (
    <>
      <header className={styles.header}>
        <div className={`container ${styles.bar}`}>
          <Logo />
          <Link to="/chargers" className={styles.find}>
            Find chargers
          </Link>
          <LogoutButton />
        </div>
      </header>
      <div className={`container ${styles.body}`}>
        <div className={styles.side}>
          <p className={styles.email}>{user.email}</p>
          <nav aria-label="Account">
            <ul className={styles.links}>
              {LINKS.map((link) => (
                <li key={link.to}>
                  <NavLink to={link.to} className={styles.link}>
                    {link.label}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
        </div>
        <main id="main" tabIndex={-1} className={styles.main}>
          {/* A different user gets fresh pages, never the previous user's data. */}
          <Outlet key={user.id} context={user} />
        </main>
      </div>
    </>
  );
}
