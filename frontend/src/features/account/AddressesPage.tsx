import { useRef, useState } from 'react';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import AddressForm from './AddressForm';
import { deleteAddress, getAddresses, type Address } from './api';
import styles from './account.module.css';

const MAX_ADDRESSES = 10; // the backend's limit

const TYPE_LABELS = { HOME: 'Home', BILLING: 'Billing' };

function addressLines(address: Address): string[] {
  return [
    address.line1,
    address.line2,
    address.locality,
    address.landmark && `Near ${address.landmark}`,
    [address.city, address.stateRegion, address.postalCode].filter(Boolean).join(', '),
    address.countryCode === 'IN' ? null : address.countryCode,
  ].filter((line): line is string => Boolean(line));
}

export default function AddressesPage() {
  const { data: addresses, setData: setAddresses, error, reload } = useApiData(getAddresses);
  const [editing, setEditing] = useState<Address | 'new' | null>(null);
  const [confirmingId, setConfirmingId] = useState<number | null>(null);
  const [deleting, setDeleting] = useState(false);
  const [message, setMessage] = useState('');
  const [failure, setFailure] = useState('');
  const headingRef = useRef<HTMLHeadingElement>(null);

  function open(target: Address | 'new') {
    setEditing(target);
    setConfirmingId(null);
    setMessage('');
    setFailure('');
  }

  /** The button that was used is gone, so focus goes back to the page heading. */
  function finish(text: string) {
    setEditing(null);
    setConfirmingId(null);
    setMessage(text);
    headingRef.current?.focus();
  }

  function handleSaved(saved: Address) {
    const list = addresses ?? [];
    setAddresses(
      list.some((a) => a.id === saved.id) ? list.map((a) => (a.id === saved.id ? saved : a)) : [...list, saved],
    );
    finish('Your address has been saved.');
  }

  async function handleDelete(id: number) {
    if (deleting) return;
    setDeleting(true);
    setFailure('');
    try {
      await deleteAddress(id).catch((reason: unknown) => {
        // Already deleted, for example in another tab.
        if (!(reason instanceof ApiError && reason.status === 404)) throw reason;
      });
      setAddresses((list) => list && list.filter((a) => a.id !== id));
      finish('The address has been deleted.');
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setDeleting(false);
    }
  }

  return (
    <>
      <title>Addresses | EVShare</title>
      <h1 ref={headingRef} tabIndex={-1} className={styles.heading}>
        Addresses
      </h1>
      <p>Your home and billing addresses. Only you and EVShare administrators can see them.</p>
      <p role="status" className={styles.message}>
        {message}
      </p>
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {!addresses && error === null && <p role="status">Loading your addresses…</p>}

      {editing && (
        <AddressForm
          key={editing === 'new' ? 'new' : editing.id}
          address={editing === 'new' ? null : editing}
          onSaved={handleSaved}
          onCancel={() => finish('')}
        />
      )}

      {addresses && !editing && (
        <>
          {addresses.length === 0 && <p>You haven’t added an address yet.</p>}
          {failure && (
            <p role="alert" className="alert">
              {failure}
            </p>
          )}
          <ul className={styles.list}>
            {addresses.map((address) => {
              const name = address.label ?? TYPE_LABELS[address.type];
              return (
                <li key={address.id}>
                  <h2>{name}</h2>
                  {address.label && <p className="muted">{TYPE_LABELS[address.type]}</p>}
                  <address>
                    {addressLines(address).map((line, index) => (
                      <span key={index}>{line}</span>
                    ))}
                  </address>
                  {confirmingId === address.id ? (
                    // Separate keys: a double press on Delete must not land on "Yes, delete".
                    <div key="confirm" className={styles.actions}>
                      <p>Delete this address?</p>
                      <button
                        type="button"
                        className="button"
                        aria-disabled={deleting}
                        onClick={() => void handleDelete(address.id)}
                      >
                        {deleting ? 'Deleting…' : 'Yes, delete'}
                      </button>
                      <button
                        type="button"
                        className="button button-outline"
                        disabled={deleting}
                        onClick={() => finish('')}
                        autoFocus
                      >
                        Keep it
                      </button>
                    </div>
                  ) : (
                    <div key="actions" className={styles.actions}>
                      <button
                        type="button"
                        className="button button-outline"
                        aria-label={`Edit ${name}`}
                        onClick={() => open(address)}
                      >
                        Edit
                      </button>
                      <button
                        type="button"
                        className="button button-outline"
                        aria-label={`Delete ${name}`}
                        onClick={() => {
                          setConfirmingId(address.id);
                          setMessage('');
                        }}
                      >
                        Delete
                      </button>
                    </div>
                  )}
                </li>
              );
            })}
          </ul>
          {addresses.length < MAX_ADDRESSES ? (
            <div>
              <button type="button" className="button" onClick={() => open('new')}>
                Add an address
              </button>
            </div>
          ) : (
            <p>You have {MAX_ADDRESSES} addresses, the most an account can hold. Delete one to add another.</p>
          )}
        </>
      )}
    </>
  );
}
