import { Link } from 'react-router';
import styles from './Logo.module.css';

export default function Logo() {
  return (
    <Link to="/" className={styles.logo} aria-label="EVShare home">
      <svg viewBox="0 0 32 32" width="30" height="30" aria-hidden="true">
        <rect width="32" height="32" rx="7" fill="#0b4f3a" />
        <path d="M7 9h18v4H7zM7 20h18v4H7z" fill="#2ef08b" />
        <path d="M7 14.5h11v4H7z" fill="#fff" />
      </svg>
      EVShare
    </Link>
  );
}
