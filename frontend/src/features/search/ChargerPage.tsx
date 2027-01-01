import { useCallback } from 'react';
import { Link, useParams } from 'react-router';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import BookingSection from '../bookings/BookingSection';
import { getCharger, listConnectorTypes } from './api';
import { ChargerFacts, ChargerKeyFacts } from './ChargerFacts';
import styles from './ChargerPage.module.css';
import { shortName } from './labels';
import PhotoGallery from './PhotoGallery';

/** One charger with everything needed to decide, and the booking itself. Open to visitors. */
export default function ChargerPage() {
  const id = useParams().chargerId!;
  const { data: charger, error, reload } = useApiData(useCallback(() => getCharger(id), [id]));
  const connectorTypes = useApiData(listConnectorTypes).data ?? [];
  const connectorName = (code: string) => shortName(connectorTypes.find((type) => type.code === code)?.name ?? code);

  if (!charger) {
    // 400: the address holds something that is not a charger number.
    const gone = error instanceof ApiError && (error.status === 404 || error.status === 400);
    return (
      <div className={`container ${styles.page}`}>
        <title>Charger | EVShare</title>
        {gone ? (
          <>
            <h1>This charger is not listed</h1>
            <p>The host may have paused or removed it.</p>
            <p>
              <Link to="/chargers">Find another charger</Link>
            </p>
          </>
        ) : error ? (
          <LoadError message={errorMessage(error)} onRetry={reload} />
        ) : (
          <p role="status">Loading charger…</p>
        )}
      </div>
    );
  }

  return (
    <div className={`container ${styles.page}`}>
      <title>{`${charger.name} | EVShare`}</title>
      <div className={styles.top}>
        <PhotoGallery chargerId={charger.id} photoIds={charger.photoIds} name={charger.name} />
        <div className={styles.intro}>
          <h1>{charger.name}</h1>
          <ChargerKeyFacts charger={charger} />
          {charger.description && <p className={styles.userText}>{charger.description}</p>}
        </div>
      </div>
      <BookingSection key={charger.id} charger={charger} connectorName={connectorName} />
      <section className={styles.about} aria-labelledby="about">
        <h2 id="about">About this charger</h2>
        <ChargerFacts charger={charger} connectorName={connectorName} />
      </section>
    </div>
  );
}
