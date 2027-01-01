import { Link } from 'react-router';
import styles from './Footer.module.css';
import Logo from './Logo';

const GROUPS = [
  {
    title: 'Drivers',
    links: [
      { to: '/chargers', label: 'Find chargers' },
      { to: '/how-it-works', label: 'How it works' },
      { to: '/register', label: 'Sign up' },
    ],
  },
  {
    title: 'Hosts',
    links: [
      { to: '/become-a-host', label: 'Become a host' },
      { to: '/login', label: 'Log in' },
    ],
  },
  {
    title: 'EVShare',
    links: [
      { to: '/about', label: 'About' },
      { to: '/faq', label: 'FAQ' },
      { to: '/contact', label: 'Contact' },
    ],
  },
];

export default function Footer() {
  return (
    <footer className={`on-dark ${styles.footer}`}>
      <div className={`container ${styles.grid}`}>
        <div className={styles.intro}>
          <Logo />
          <p>EV chargers shared by people and businesses across India, booked by the hour.</p>
        </div>
        <nav aria-label="Footer" className={styles.groups}>
          {GROUPS.map((group) => (
            <div key={group.title}>
              <h2 className={styles.title}>{group.title}</h2>
              <ul>
                {group.links.map((link) => (
                  <li key={link.to}>
                    <Link to={link.to}>{link.label}</Link>
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </nav>
      </div>
      <p className={`container ${styles.legal}`}>© {new Date().getFullYear()} EVShare</p>
    </footer>
  );
}
