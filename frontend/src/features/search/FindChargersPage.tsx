import { lazy, Suspense, useCallback, useRef, useState, useSyncExternalStore, type FormEvent } from 'react';
import { Link, useSearchParams } from 'react-router';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import Field from '../../components/Field';
import LoadError from '../../components/LoadError';
import { listAmenities, listConnectorTypes, searchChargers, type ChargerSummary } from './api';
import { availabilityLabel } from './availability';
import ChargerCard from './ChargerCard';
import ChargerPreview from './ChargerPreview';
import FiltersDialog from './FiltersDialog';
import styles from './FindChargersPage.module.css';
import { shortName } from './labels';
import { around, centreOf, DEFAULT_RADIUS_KM, FILTERS, RADIUS_OPTIONS, withChanges, type Changes } from './searchParams';

// Leaflet is only downloaded when a map is shown.
const ChargerMap = lazy(() => import('./ChargerMap'));

const NO_CHARGERS: ChargerSummary[] = [];

const wideScreen = () => window.matchMedia('(min-width: 60rem)');
function onWidthChange(notify: () => void) {
  const query = wideScreen();
  query.addEventListener('change', notify);
  return () => query.removeEventListener('change', notify);
}

/** Why the browser did not give a position. The codes are those of GeolocationPositionError. */
function locationProblem(code?: number): string {
  if (code === 1) {
    return 'Location access is off for this site. Search by city, area or PIN code instead, or allow location in your browser settings and try again.';
  }
  return 'We couldn’t find your location. Try again, or search by city, area or PIN code.';
}

export default function FindChargersPage() {
  const [params, setParams] = useSearchParams();
  const latestParams = useRef(params);
  latestParams.current = params;
  const wide = useSyncExternalStore(onWidthChange, () => wideScreen().matches);
  const [filtersOpen, setFiltersOpen] = useState(false);
  const [highlightedId, setHighlightedId] = useState<number | null>(null);
  const [locating, setLocating] = useState(false);
  const [locationError, setLocationError] = useState<string | null>(null);
  const locateRun = useRef(0);
  const resultsTitle = useRef<HTMLHeadingElement>(null);

  // What is only about the display must not repeat the search.
  const searchKey = withChanges(params, { view: null, charger: null }).toString();
  const load = useCallback(async () => {
    const searched = new URLSearchParams(searchKey);
    return { searchKey, centre: centreOf(searched), origin: searched.get('origin'), ...(await searchChargers(searched)) };
  }, [searchKey]);
  const { data, error, reload } = useApiData(load);
  const loading = data?.searchKey !== searchKey && !error;
  const result = data?.searchKey === searchKey ? data : null;

  const connectorTypes = useApiData(listConnectorTypes).data ?? [];
  const amenities = useApiData(listAmenities).data ?? [];
  const connectorName = (code: string) =>
    shortName(connectorTypes.find((type) => type.code === code)?.name ?? code);

  const place = params.get('place') ?? '';
  const origin = params.get('origin');
  const centre = centreOf(params);
  const page = Math.max(1, Number(params.get('page')) || 1);
  const charger = params.get('charger');
  const view = params.get('view');
  const showMap = wide ? view !== 'list' : view === 'map';
  const showList = wide || !showMap;
  const filterCount = new Set(FILTERS.filter((name) => params.get(name)).map((name) => name.replace('max', 'min'))).size;

  function update(changes: Changes, options?: { replace: boolean }) {
    setParams(withChanges(latestParams.current, changes), options);
  }

  /** Any other way of choosing where to search makes a pending location request pointless. */
  function searchWhere(changes: Changes) {
    locateRun.current++;
    setLocating(false);
    setLocationError(null);
    update(changes);
  }

  function handlePlace(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const typed = String(new FormData(event.currentTarget).get('place')).trim();
    searchWhere({
      place: typed,
      latitude: null,
      longitude: null,
      radiusKm: null,
      origin: null,
      sort: params.get('sort') === 'distance' ? null : params.get('sort'),
    });
  }

  function handleLocate() {
    setLocationError(null);
    if (!navigator.geolocation) {
      setLocationError(locationProblem());
      return;
    }
    const run = ++locateRun.current;
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        if (run !== locateRun.current) return;
        setLocating(false);
        update({
          ...around(coords.latitude, coords.longitude, centreOf(latestParams.current)?.radiusKm ?? DEFAULT_RADIUS_KM),
          origin: 'me',
          place: null,
          sort: null,
        });
      },
      ({ code }) => {
        if (run !== locateRun.current) return;
        setLocating(false);
        setLocationError(locationProblem(code));
      },
      { timeout: 10_000, maximumAge: 300_000 },
    );
  }

  // A typed place has no coordinates of its own; the middle of the chargers found there stands in for it.
  const canSetRadius = centre !== null || (place !== '' && Boolean(result?.items.length));
  function handleRadius(radiusKm: string) {
    if (centre || !result) {
      update({ radiusKm });
      return;
    }
    const mean = (pick: 'latitude' | 'longitude') =>
      result.items.reduce((sum, item) => sum + item.approximateLocation[pick], 0) / result.items.length;
    searchWhere(around(mean('latitude'), mean('longitude'), Number(radiusKm)));
  }

  const pageLink = (target: number) => `?${withChanges(params, { page: String(target) })}`;
  function showResultsTop() {
    resultsTitle.current?.focus({ preventScroll: true });
    resultsTitle.current?.scrollIntoView();
  }

  const where = centre
    ? `within ${centre.radiusKm} km of ${place || (origin === 'map' ? 'the map centre' : 'your location')}`
    : place && `for “${place}”`;
  const count = result?.totalItems ?? 0;
  const title = result ? `${count} ${count === 1 ? 'charger' : 'chargers'} ${where}`.trim() : error ? 'Chargers' : 'Searching…';
  const badRequest = error instanceof ApiError && error.status === 400 ? error : null;

  return (
    <div className={styles.page}>
      <title>Find chargers | EVShare</title>
      <h1>Find a charger</h1>

      <div className={styles.bar}>
        {/* The key resets the field when the address changes, e.g. on Back. */}
        <form key={place} role="search" className={styles.place} onSubmit={handlePlace}>
          <Field label="City, area or PIN code">
            {(control) => (
              <input
                {...control}
                name="place"
                defaultValue={place}
                maxLength={100}
                placeholder={origin === 'me' ? 'Near you' : origin === 'map' ? 'Map area' : 'Indiranagar, Bengaluru'}
              />
            )}
          </Field>
          <button type="submit" className="button">
            Search
          </button>
        </form>
        <button
          type="button"
          className="button button-outline"
          aria-disabled={locating}
          onClick={() => !locating && handleLocate()}
        >
          {locating ? 'Finding you…' : 'Use my location'}
        </button>
        <Field label="Distance">
          {(control) => (
            <select
              {...control}
              value={centre ? String(centre.radiusKm) : ''}
              disabled={!canSetRadius}
              title={canSetRadius ? undefined : 'Search for a place or use your location first'}
              onChange={(event) => handleRadius(event.target.value)}
            >
              {!centre && <option value="">Any distance</option>}
              {[...new Set([...RADIUS_OPTIONS, ...(centre ? [centre.radiusKm] : [])])]
                .sort((a, b) => a - b)
                .map((km) => (
                  <option key={km} value={km}>
                    Within {km} km
                  </option>
                ))}
            </select>
          )}
        </Field>
        <Field label="Sort by">
          {(control) => (
            <select
              {...control}
              value={params.get('sort') ?? ''}
              onChange={(event) => update({ sort: event.target.value })}
            >
              <option value="">{centre ? 'Nearest' : 'Newest'}</option>
              <option value="price">Lowest price</option>
              <option value="price,desc">Highest price</option>
              <option value="rating">Best rated</option>
              <option value="power">Most powerful</option>
              {centre && <option value="newest">Newest</option>}
            </select>
          )}
        </Field>
        <button type="button" className="button button-outline" onClick={() => setFiltersOpen(true)}>
          Filters{filterCount > 0 && ` (${filterCount})`}
        </button>
      </div>

      {locationError && (
        <p role="alert" className="alert">
          {locationError}
        </p>
      )}

      <div className={styles.head}>
        <h2 ref={resultsTitle} tabIndex={-1}>
          <span role="status">{title}</span>
        </h2>
        <button
          type="button"
          className={`button ${wide ? 'button-outline' : styles.floating}`}
          onClick={() => {
            update({ view: showMap ? 'list' : 'map' }, { replace: true });
            if (!wide) showResultsTop();
          }}
        >
          {wide ? (showMap ? 'Hide map' : 'Show map') : showMap ? 'Show list' : 'Show map'}
        </button>
      </div>

      <div className={showMap && showList ? styles.split : undefined}>
        {error !== null && (
          <div className={styles.message}>
            {badRequest ? (
              <>
                <p role="alert" className="alert">
                  {badRequest.fieldErrors.map(({ message }) => message).join(' ') || badRequest.message}
                </p>
                <button type="button" className="button button-outline" onClick={() => setParams({})}>
                  Clear search
                </button>
              </>
            ) : (
              <LoadError message={errorMessage(error)} onRetry={reload} />
            )}
          </div>
        )}

        {showList && !error && (
          <section aria-label="Results" aria-busy={loading} className={loading ? styles.loading : undefined}>
            {result && count === 0 && (
              <div className={styles.message}>
                <p>
                  {filterCount > 0
                    ? 'No charger matches these filters here. Remove some filters or search a wider area.'
                    : centre
                      ? 'No charger is shared here yet. Try a larger distance or another place.'
                      : 'No charger is shared here yet. Check the spelling, try a nearby city, or move the map and search there.'}
                </p>
                {filterCount > 0 && (
                  <button
                    type="button"
                    className="button button-outline"
                    onClick={() => update(Object.fromEntries(FILTERS.map((name) => [name, null])))}
                  >
                    Clear filters
                  </button>
                )}
                {(place || centre) && (
                  <button type="button" className="button button-outline" onClick={() => setParams({})}>
                    Show all chargers
                  </button>
                )}
              </div>
            )}
            {result && count > 0 && result.items.length === 0 && (
              <div className={styles.message}>
                <p>There are no more chargers on this page.</p>
                <Link to={pageLink(1)}>Go to the first page</Link>
              </div>
            )}
            <ul className={styles.results}>
              {data?.items.map((item) => (
                <ChargerCard
                  key={item.id}
                  charger={item}
                  connectorName={connectorName}
                  distanceFrom={data.origin === 'me' ? null : place || 'the map centre'}
                  availability={availabilityLabel(item.nextAvailable, {
                    date: new URLSearchParams(data.searchKey).get('availableDate'),
                    time: new URLSearchParams(data.searchKey).get('availableTime'),
                  })}
                  to={`?${withChanges(params, { charger: String(item.id) })}`}
                  onHighlight={setHighlightedId}
                />
              ))}
            </ul>
            {result && result.totalPages > 1 && result.items.length > 0 && (
              <nav aria-label="Result pages" className={styles.pages}>
                {page > 1 && (
                  <Link to={pageLink(page - 1)} className="button button-outline" onClick={showResultsTop}>
                    Previous
                  </Link>
                )}
                <span>
                  Page {page} of {result.totalPages}
                </span>
                {page < result.totalPages && (
                  <Link to={pageLink(page + 1)} className="button button-outline" onClick={showResultsTop}>
                    Next
                  </Link>
                )}
              </nav>
            )}
          </section>
        )}

        {showMap && (
          <div className={styles.map}>
            <Suspense fallback={<p role="status">Loading map…</p>}>
              <ChargerMap
                chargers={data?.items ?? NO_CHARGERS}
                centre={data?.centre ?? null}
                origin={data?.origin ?? null}
                highlightedId={highlightedId}
                onSelect={(id) => update({ charger: String(id) })}
                onSearchArea={(latitude, longitude, radiusKm) =>
                  searchWhere({ ...around(latitude, longitude, radiusKm), origin: 'map', place: null, sort: params.get('sort') })
                }
              />
            </Suspense>
          </div>
        )}
      </div>

      {filtersOpen && (
        <FiltersDialog
          params={params}
          connectorTypes={connectorTypes}
          amenities={amenities}
          onClose={() => setFiltersOpen(false)}
          onApply={(changes) => {
            setFiltersOpen(false);
            update(changes);
          }}
        />
      )}
      {charger && /^\d+$/.test(charger) && (
        <ChargerPreview
          key={charger}
          id={charger}
          connectorName={connectorName}
          date={params.get('availableDate')}
          onClose={() => update({ charger: null }, { replace: true })}
        />
      )}
    </div>
  );
}
