import { useState } from 'react';
import { errorMessage } from '../../api/errorMessage';
import { logout } from '../../api/session';
import styles from './LogoutButton.module.css';

export default function LogoutButton() {
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState('');

  async function handleClick() {
    if (pending) return;
    setPending(true);
    setFailure('');
    try {
      await logout();
    } catch (error) {
      setFailure(`You are still logged in. ${errorMessage(error)}`);
    } finally {
      setPending(false);
    }
  }

  return (
    <div className={styles.logout}>
      <button type="button" className="button button-outline" aria-disabled={pending} onClick={handleClick}>
        {pending ? 'Logging out…' : 'Log out'}
      </button>
      {failure && (
        <p role="alert" className={`alert ${styles.failure}`}>
          {failure}
        </p>
      )}
    </div>
  );
}
