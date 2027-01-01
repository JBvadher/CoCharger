import { useCallback } from 'react';
import { Link } from 'react-router';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import Modal from '../../components/Modal';
import { formatDay } from '../../lib/localTime';
import { getAvailability, getCharger, type ChargerDetail } from './api';
import { freePeriods } from './availability';
import { ChargerFacts, ChargerKeyFacts } from './ChargerFacts';
import facts from './ChargerFacts.module.css';
import ChargerPhoto from './ChargerPhoto';
import styles from './ChargerPreview.module.css';

interface Props {
  id: string;
  connectorName: (code: string) => string;
  /** The searched date, kept for booking. */
  date: string | null;
  onClose: () => void;
}

export default function ChargerPreview({ id, connectorName, date, onClose }: Props) {
  const { data: charger, error, reload } = useApiData(useCallback(() => getCharger(id), [id]));

  return (
    <Modal title={charger?.name ?? 'Charger'} onClose={onClose}>
      <div className={styles.body}>
        {charger ? (
          <Details charger={charger} connectorName={connectorName} date={date} />
        ) : error instanceof ApiError && error.status === 404 ? (
          <p>This charger is no longer listed. Close this panel to see other chargers.</p>
        ) : error ? (
          <LoadError message={errorMessage(error)} onRetry={reload} />
        ) : (
          <p role="status">Loading charger…</p>
        )}
      </div>
    </Modal>
  );
}

function Details({ charger, connectorName, date }: { charger: ChargerDetail } & Pick<Props, 'connectorName' | 'date'>) {
  return (
    <>
      {charger.photoIds.length > 1 ? (
        <ul className={styles.photos} tabIndex={0} aria-label="Photos">
          {charger.photoIds.map((photoId, index) => (
            <li key={photoId}>
              <ChargerPhoto
                chargerId={charger.id}
                photoId={photoId}
                alt={`${charger.name}, photo ${index + 1} of ${charger.photoIds.length}`}
              />
            </li>
          ))}
        </ul>
      ) : (
        <ChargerPhoto chargerId={charger.id} photoId={charger.photoIds[0]} alt={charger.name} />
      )}

      <ChargerKeyFacts charger={charger} />
      <Link to={`/chargers/${charger.id}${date ? `?date=${date}` : ''}`} className="button">
        Choose a time and book
      </Link>

      {charger.description && <p className={styles.userText}>{charger.description}</p>}

      <FreeTimes id={charger.id} />

      <section>
        <h3>About this charger</h3>
        <ChargerFacts charger={charger} connectorName={connectorName} />
      </section>
    </>
  );
}

function FreeTimes({ id }: { id: number }) {
  const { data, error, reload } = useApiData(useCallback(() => getAvailability(id, 7), [id]));

  return (
    <section>
      <h3>Free times this week</h3>
      {data ? (
        <dl className={facts.facts}>
          {data.days.map((day) => (
            <div key={day.date}>
              <dt>{formatDay(day.date)}</dt>
              <dd className={day.slots.length ? styles.free : 'muted'}>{freePeriods(day).join(', ') || 'Not free'}</dd>
            </div>
          ))}
        </dl>
      ) : error ? (
        <LoadError message={errorMessage(error)} onRetry={reload} />
      ) : (
        <p role="status">Loading free times…</p>
      )}
    </section>
  );
}
