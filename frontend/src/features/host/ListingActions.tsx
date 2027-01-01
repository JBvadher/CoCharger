import { useState } from 'react';
import { errorMessage } from '../../api/errorMessage';
import { changeListing, type Listing, type ListingStatus } from './api';
import styles from '../../components/Page.module.css';

type Action = 'resume' | 'pause' | 'archive';

const DONE: Record<Action, string> = { resume: 'is live now', pause: 'is paused', archive: 'has been archived' };

interface Props {
  listing: { id: number; name: string; status: ListingStatus };
  /** Called with the new state and a sentence saying what happened. */
  onDone: (changed: Listing, message: string) => void;
}

/** Go live, pause and archive, as far as the listing's status allows. */
export default function ListingActions({ listing, onDone }: Props) {
  const [pending, setPending] = useState<Action | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [failure, setFailure] = useState('');
  const { id, name, status } = listing;

  async function run(action: Action) {
    if (pending) return;
    setPending(action);
    setFailure('');
    try {
      const changed = await changeListing(id, action);
      setConfirming(false);
      onDone(changed, `“${name}” ${DONE[action]}.`);
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setPending(null);
    }
  }

  if (status === 'ARCHIVED') return null;
  const button = (action: 'resume' | 'pause', label: string) => (
    <button
      type="button"
      className={action === 'resume' ? 'button' : 'button button-outline'}
      aria-label={`${label}: ${name}`}
      aria-disabled={pending !== null}
      onClick={() => void run(action)}
    >
      {pending === action ? 'Saving…' : label}
    </button>
  );

  return (
    <div className={styles.actions}>
      {failure && (
        <p role="alert" className="alert">
          {failure}
        </p>
      )}
      {confirming ? (
        // Separate keys: a double press on Archive must not land on "Yes, archive".
        <div key="confirm" className={styles.actions}>
          <p>Archive “{name}” for good? An archived listing can’t be brought back.</p>
          <button type="button" className="button" aria-disabled={pending !== null} onClick={() => void run('archive')}>
            {pending ? 'Archiving…' : 'Yes, archive'}
          </button>
          <button
            type="button"
            className="button button-outline"
            disabled={pending !== null}
            onClick={() => setConfirming(false)}
            autoFocus
          >
            Keep it
          </button>
        </div>
      ) : (
        <div key="actions" className={styles.actions}>
          {status === 'APPROVED' && button('resume', 'Go live')}
          {status === 'PAUSED' && button('resume', 'Resume')}
          {status === 'PUBLISHED' && button('pause', 'Pause')}
          <button
            type="button"
            className="button button-outline"
            aria-label={`Archive: ${name}`}
            onClick={() => {
              setFailure('');
              setConfirming(true);
            }}
          >
            Archive
          </button>
        </div>
      )}
    </div>
  );
}
