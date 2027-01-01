import { useCallback } from 'react';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import Modal from '../../components/Modal';
import { formatMoney } from '../../lib/formatMoney';
import { getAvailability, getCharger, type ChargerDetail } from './api';
import { formatDay, freePeriods } from './availability';
import ChargerPhoto from './ChargerPhoto';
import styles from './ChargerPreview.module.css';
import { formatDuration, ratingLabel } from './labels';

const PARKING = { DRIVEWAY: 'Driveway', GARAGE: 'Garage', STREET: 'Street', CAR_PARK: 'Car park' };

interface Props {
  id: string;
  connectorName: (code: string) => string;
  onClose: () => void;
}

export default function ChargerPreview({ id, connectorName, onClose }: Props) {
  const { data: charger, error, reload } = useApiData(useCallback(() => getCharger(id), [id]));

  return (
    <Modal title={charger?.name ?? 'Charger'} onClose={onClose}>
      <div className={styles.body}>
        {charger ? (
          <Details charger={charger} connectorName={connectorName} />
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

function Details({ charger, connectorName }: { charger: ChargerDetail; connectorName: Props['connectorName'] }) {
  const { pricing, bookingRules } = charger;
  const facts: [string, string | undefined][] = [
    ['Power', `${charger.powerKw} kW ${charger.chargerType}`],
    ['Connector', charger.connectorTypes.map(connectorName).join(', ')],
    ['Cable', charger.tetheredCable ? 'Attached to the charger' : 'Bring your own'],
    ['Charging points', String(charger.numberOfConnectors)],
    ['Charger model', [charger.manufacturer, charger.model].filter(Boolean).join(' ')],
    ['Parking', [PARKING[charger.parkingType], charger.parkingDetails].filter(Boolean).join('. ')],
    [
      'Booking length',
      `${formatDuration(bookingRules.minDurationMinutes)} to ${formatDuration(bookingRules.maxDurationMinutes)}`,
    ],
    ['Amenities', charger.amenities.map(({ name }) => name).join(', ')],
    ['House rules', charger.houseRules],
    ['Host', `${charger.host.displayName}, member since ${charger.host.memberSince.slice(0, 4)}`],
  ];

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

      <div>
        <p className={styles.price}>
          <strong>{formatMoney(pricing.hourlyRate, pricing.currency)}</strong> per hour
          {pricing.minimumPrice !== undefined &&
            `, at least ${formatMoney(pricing.minimumPrice, pricing.currency)} per booking`}
        </p>
        <p>{ratingLabel(charger)}</p>
        <p className="muted">
          {[charger.area, charger.city].filter(Boolean).join(', ')}. The map shows an approximate area; the exact
          address is shared after a confirmed booking.
        </p>
      </div>

      {charger.description && <p className={styles.userText}>{charger.description}</p>}

      <FreeTimes id={String(charger.id)} />

      <section>
        <h3>About this charger</h3>
        <dl className={styles.facts}>
          {facts.map(
            ([term, value]) =>
              value && (
                <div key={term}>
                  <dt>{term}</dt>
                  <dd className={styles.userText}>{value}</dd>
                </div>
              ),
          )}
        </dl>
      </section>

      <p className="notice">Booking on this site is not open yet. You can already compare chargers and free times.</p>
    </>
  );
}

function FreeTimes({ id }: { id: string }) {
  const { data, error, reload } = useApiData(useCallback(() => getAvailability(id), [id]));

  return (
    <section>
      <h3>Free times this week</h3>
      {data ? (
        <dl className={styles.facts}>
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
