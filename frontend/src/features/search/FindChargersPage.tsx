import type { FormEvent } from 'react';
import { useSearchParams } from 'react-router';
import Field from '../../components/Field';
import PageHeader from '../../components/PageHeader';
import { formatMoney } from '../../lib/formatMoney';
import DayStrip, { DayScale } from './DayStrip';
import styles from './FindChargersPage.module.css';
import { CONNECTOR_NAMES, filterSampleChargers } from './sampleChargers';

export default function FindChargersPage() {
  const [params, setParams] = useSearchParams();
  const place = params.get('place') ?? '';
  const connectorType = params.get('connectorType') ?? '';
  const chargerType = params.get('chargerType') ?? '';
  const chargers = filterSampleChargers({ place, connectorType, chargerType });

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const next = new URLSearchParams();
    new FormData(event.currentTarget).forEach((value, name) => {
      const text = String(value).trim();
      if (text) next.set(name, text);
    });
    setParams(next);
  }

  return (
    <>
      <title>Find chargers | EVShare</title>
      <PageHeader
        title="Find a charger"
        intro="Search by city or area, then narrow it down to the connector your EV uses."
      />
      <div className={`container ${styles.layout}`}>
        {/* The key resets the fields when the address changes, e.g. on Back or Clear. */}
        <form key={params.toString()} role="search" className={styles.filters} onSubmit={handleSubmit}>
          <Field label="City or area">
            {(control) => (
              <input {...control} name="place" defaultValue={place} maxLength={100} placeholder="Bengaluru" />
            )}
          </Field>
          <Field label="Connector">
            {(control) => (
              <select {...control} name="connectorType" defaultValue={connectorType}>
                <option value="">Any connector</option>
                {Object.entries(CONNECTOR_NAMES).map(([code, name]) => (
                  <option key={code} value={code}>
                    {name}
                  </option>
                ))}
              </select>
            )}
          </Field>
          <Field label="Charging speed">
            {(control) => (
              <select {...control} name="chargerType" defaultValue={chargerType}>
                <option value="">Any speed</option>
                <option value="AC">AC, for longer stays</option>
                <option value="DC">DC, fast charging</option>
              </select>
            )}
          </Field>
          <button type="submit" className="button">
            Search
          </button>
        </form>

        <section aria-labelledby="results-title">
          <div className={styles.resultsHead}>
            <h2 id="results-title">
              <span role="status">
                {chargers.length} sample {chargers.length === 1 ? 'charger' : 'chargers'}
              </span>
            </h2>
            <p className="notice">
              These are sample listings that show how results will look. Live chargers and booking are not open yet.
            </p>
          </div>

          {chargers.length === 0 ? (
            <div className={styles.empty}>
              <p>No sample charger matches this search. Try another city, or any connector.</p>
              <button type="button" className="button button-outline" onClick={() => setParams({})}>
                Clear search
              </button>
            </div>
          ) : (
            <ul className={styles.results}>
              {chargers.map((charger) => (
                <li key={charger.name} className={styles.card}>
                  <div className={styles.cardHead}>
                    <div>
                      <h3>{charger.name}</h3>
                      <p className="muted">
                        {charger.area}, {charger.city}
                      </p>
                    </div>
                    <p className={styles.price}>
                      <strong>{formatMoney(charger.hourlyRate)}</strong> per hour
                    </p>
                  </div>
                  <p>
                    {CONNECTOR_NAMES[charger.connectorType]}, {charger.powerKw} kW {charger.chargerType}
                  </p>
                  <div>
                    <DayStrip free={charger.free} />
                    <DayScale />
                  </div>
                </li>
              ))}
            </ul>
          )}
          {chargers.length > 0 && <p className={`muted ${styles.key}`}>Green hours are free in this example day.</p>}
        </section>
      </div>
    </>
  );
}
