import { Link, NavLink, Outlet, useLocation, useOutletContext } from 'react-router';
import type { SessionUser } from '../api/session';
import LogoutButton from '../features/auth/LogoutButton';
import styles from './AccountLayout.module.css';
import Logo from './Logo';

const DRIVER_LINKS = [
  { to: '/dashboard', label: 'Dashboard' },
  { to: '/bookings', label: 'My bookings' },
  { to: '/vehicles', label: 'My vehicles' },
];

const ACCOUNT_LINKS = [
  { to: '/account/profile', label: 'Profile' },
  { to: '/account/addresses', label: 'Addresses' },
  { to: '/account/password', label: 'Password' },
];

const HOST_LINKS = [
  { to: '/host', label: 'Hosting', end: true },
  { to: '/host/chargers', label: 'My chargers' },
  { to: '/host/onboarding', label: 'Host verification' },
];

const BECOME_HOST_LINKS = [{ to: '/host/onboarding', label: 'Become a host' }];

/** Frame of the signed-in pages. */
export default function AccountLayout() {
  const user = useOutletContext<SessionUser>();
  const isForm = useLocation().pathname.startsWith('/account');
  const hostLinks = user.roles.includes('HOST') ? HOST_LINKS : BECOME_HOST_LINKS;
  const links = [...DRIVER_LINKS, ...hostLinks, ...ACCOUNT_LINKS];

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
              {links.map(({ label, ...link }) => (
                <li key={link.to}>
                  <NavLink {...link} className={styles.link}>
                    {label}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
        </div>
        <main id="main" tabIndex={-1} className={`${styles.main} ${isForm ? '' : styles.wide}`}>
          {/* A different user gets fresh pages, never the previous user's data. */}
          <Outlet key={user.id} context={user} />
        </main>
      </div>
    </>
  );
}
