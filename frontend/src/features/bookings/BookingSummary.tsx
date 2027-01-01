import { useCallback, useEffect, useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useSession } from '../../api/session';
import { useApiData } from '../../api/useApiData';
import Field from '../../components/Field';
import LoadError from '../../components/LoadError';
import { formatPeriod } from '../../lib/localTime';
import type { ChargerDetail } from '../search/api';
import { getVehicles, vehicleName, type Vehicle } from '../vehicles/api';
import { createBooking, getQuote, newIdempotencyKey, type BookingRequest } from './api';
import styles from './BookingSection.module.css';
import { FIX_LINKS, isTimeProblem } from './labels';
import PriceBreakdown, { CancellationTerms } from './PriceBreakdown';

interface Props {
  charger: ChargerDetail;
  connectorName: (code: string) => string;
  time: { startAt: string; minutes: number; localStart: string; localEnd: string } | null;
  onRefused: (reason: ApiError) => void;
}

/** What is about to be booked, with the backend's price. */
export default function BookingSummary(props: Props) {
  const { charger, time } = props;
  const session = useSession();
  const { pathname, search } = useLocation();

  return (
    <section className={styles.summary} aria-labelledby="summary">
      <h3 id="summary">Your booking</h3>
      <p>{charger.name}</p>
      <p className={time ? styles.when : 'muted'}>
        {time ? formatPeriod(time.localStart, time.localEnd) : 'Choose a day and a start time to see the price.'}
      </p>
      {session.status === 'authenticated' ? (
        <VehicleAndPrice key={session.user.id} {...props} />
      ) : session.status === 'loading' ? (
        <p role="status">Checking your account…</p>
      ) : (
        <>
          <p>Log in to see the total price and book. Your choice is kept.</p>
          <Link to="/login" state={{ from: pathname + search }} className="button">
            Log in to book
          </Link>
          <p>
            New to EVShare?{' '}
            <Link to="/register" state={{ from: pathname + search }}>
              Sign up
            </Link>
          </p>
        </>
      )}
    </section>
  );
}

function VehicleAndPrice({ charger, connectorName, time, onRefused }: Props) {
  const { data: vehicles, error, reload } = useApiData(getVehicles);
  const [chosenId, setChosenId] = useState<number>();
  const { pathname, search } = useLocation();

  if (error !== null) return <LoadError message={errorMessage(error)} onRetry={reload} />;
  if (!vehicles) return <p role="status">Loading your vehicles…</p>;

  const fits = (vehicle: Vehicle) =>
    charger.connectorTypes.some((connector) => vehicle.compatibleConnectorTypes.includes(connector));
  // The list starts with the default vehicle.
  const vehicle = vehicles.find(({ id }) => id === chosenId) ?? vehicles.find(fits);
  const toVehicles = (label: string) => (
    <Link to="/vehicles" state={{ returnTo: pathname + search }}>
      {label}
    </Link>
  );

  if (!vehicle) {
    const connectors = charger.connectorTypes.map(connectorName).join(', ');
    return (
      <p className="notice">
        {vehicles.length === 0
          ? 'Add your vehicle first, so EVShare can check that this charger fits. '
          : `None of your vehicles fits this charger (${connectors}). `}
        {toVehicles(vehicles.length === 0 ? 'Add a vehicle' : 'See your vehicles')}
      </p>
    );
  }

  return (
    <>
      <Field label="Vehicle">
        {(control) => (
          <select {...control} value={vehicle.id} onChange={(event) => setChosenId(Number(event.target.value))}>
            {vehicles.map((one) => (
              <option key={one.id} value={one.id} disabled={!fits(one)}>
                {vehicleName(one)}
                {!fits(one) && ', does not fit'}
              </option>
            ))}
          </select>
        )}
      </Field>
      {time && (
        <PriceAndReserve
          // Another choice starts over: a new price and a new idempotency key.
          key={`${vehicle.id} ${time.startAt} ${time.minutes}`}
          request={{
            chargerId: charger.id,
            vehicleId: vehicle.id,
            startAt: time.startAt,
            durationMinutes: time.minutes,
          }}
          connectorName={connectorName}
          onRefused={onRefused}
        />
      )}
    </>
  );
}

interface PriceProps extends Pick<Props, 'connectorName' | 'onRefused'> {
  request: BookingRequest;
}

function PriceAndReserve({ request: initialRequest, connectorName, onRefused }: PriceProps) {
  const [request] = useState(initialRequest);
  const [idempotencyKey] = useState(newIdempotencyKey);
  const { data: quote, error, reload } = useApiData(useCallback(() => getQuote(request), [request]));
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState<unknown>(null);
  const navigate = useNavigate();

  const refuse = useRef(onRefused);
  useEffect(() => {
    refuse.current = onRefused;
  });
  useEffect(() => {
    if (isTimeProblem(error)) refuse.current(error);
  }, [error]);

  async function reserve() {
    if (pending) return;
    setPending(true);
    setFailure(null);
    try {
      const { booking } = await createBooking(request, idempotencyKey);
      // The time is this driver's now. Coming back here must not offer it, or call it taken.
      await navigate({ search: '' }, { replace: true });
      await navigate(`/bookings/${booking.reference}`);
    } catch (reason) {
      if (isTimeProblem(reason)) {
        onRefused(reason);
      } else {
        setFailure(reason);
        setPending(false);
      }
    }
  }

  const problem = error ?? failure;
  const fix = problem instanceof ApiError ? FIX_LINKS[problem.code] : undefined;
  return (
    <div className={styles.quote}>
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {quote ? (
        <>
          <p>Connector: {connectorName(quote.connectorType)}</p>
          <PriceBreakdown items={quote.priceItems} total={quote.totalAmount} currency={quote.currency} />
          <CancellationTerms policy={quote.cancellationPolicy} />
          {failure !== null && (
            <p role="alert" className="alert">
              {errorMessage(failure)}
            </p>
          )}
        </>
      ) : (
        error === null && <p role="status">Checking the time and price…</p>
      )}
      {fix && <Link to={fix.to}>{fix.label}</Link>}
      {quote && (
        <>
          <button type="button" className="button" aria-disabled={pending} onClick={() => void reserve()}>
            {pending ? 'Reserving…' : 'Reserve and go to payment'}
          </button>
          <p className="muted">You pay on the next page. Until then the time is held for you for a few minutes.</p>
        </>
      )}
    </div>
  );
}
