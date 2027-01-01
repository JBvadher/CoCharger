import { useCallback, useRef, useState, type ReactNode } from 'react';
import { Link, useParams } from 'react-router';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import shared from '../../components/Page.module.css';
import StatusBadge from '../../components/StatusBadge';
import { formatMoney } from '../../lib/formatMoney';
import { formatMoment, formatPeriod } from '../../lib/localTime';
import { listConnectorTypes } from '../search/api';
import { shortName } from '../search/labels';
import { getBooking, type Actor, type BookingDetail } from './api';
import styles from './BookingPage.module.css';
import CancelDialog from './CancelDialog';
import { BOOKING_STATUS } from './labels';
import PaymentStep from './PaymentStep';
import PriceBreakdown, { CancellationTerms } from './PriceBreakdown';

const BY: Record<Actor, string> = { DRIVER: 'you', HOST: 'the host', ADMIN: 'EVShare', SYSTEM: 'EVShare' };

/** What the status means for the driver. */
function explain({ booking, payBefore, cancellation, refunds }: BookingDetail): string {
  const cancelled = cancellation && `Cancelled by ${BY[cancellation.by]}.`;
  const refund = refunds.at(-1);
  const amount = refund && `${formatMoney(refund.amount, refund.currency)} (${refund.percent}%)`;
  switch (booking.status) {
    case 'PENDING_PAYMENT':
      return payBefore
        ? 'Your time is held, but not confirmed until you pay.'
        : 'The time to pay has run out, so this time is no longer held for you.';
    case 'CONFIRMED':
      return Date.parse(booking.startAt) > Date.now() ? 'The charger is yours for this time.' : 'This booking was confirmed.';
    case 'IN_PROGRESS':
      return 'Your charging session is running.';
    case 'COMPLETED':
      return 'This booking is over.';
    case 'EXPIRED':
      return 'It was not paid in time, so this time is no longer held for you.';
    case 'CANCELLED':
      return `${cancelled ?? 'Cancelled.'} Nothing is refunded.`;
    case 'REFUND_PENDING':
      return [cancelled, amount ? `Your refund of ${amount} is being processed.` : 'Your refund is being processed.']
        .filter(Boolean)
        .join(' ');
    case 'REFUNDED':
      return [cancelled, amount ? `${amount} was refunded.` : 'Your payment was refunded.'].filter(Boolean).join(' ');
    case 'DISPUTED':
      return 'EVShare is looking into a problem with this booking.';
  }
}

export default function BookingPage() {
  const reference = useParams().reference!;
  const { data, setData, error, reload } = useApiData(useCallback(() => getBooking(reference), [reference]));
  const connectorTypes = useApiData(listConnectorTypes).data ?? [];
  const [message, setMessage] = useState('');
  const [outdated, setOutdated] = useState('');
  const [cancelling, setCancelling] = useState(false);
  const headingRef = useRef<HTMLHeadingElement>(null);

  function update(next: BookingDetail, text: string) {
    setData(next);
    setOutdated('');
    setMessage(text);
    headingRef.current?.focus();
  }

  if (!data) {
    return (
      <>
        <title>Booking | EVShare</title>
        <h1>Booking</h1>
        {error instanceof ApiError && error.status === 404 ? (
          <p>You have no booking with this reference.</p>
        ) : error !== null ? (
          <LoadError message={errorMessage(error)} onRetry={reload} />
        ) : (
          <p role="status">Loading your booking…</p>
        )}
        <p>
          <Link to="/bookings">See all your bookings</Link>
        </p>
      </>
    );
  }

  const { booking, site } = data;
  const payable = booking.status === 'PENDING_PAYMENT' && data.payBefore;
  const cancellable =
    (booking.status === 'CONFIRMED' || payable) && Date.parse(booking.startAt) > Date.now();
  const over = ['EXPIRED', 'CANCELLED', 'REFUND_PENDING', 'REFUNDED', 'COMPLETED'].includes(booking.status);
  const connector = connectorTypes.find(({ code }) => code === data.connectorType)?.name ?? data.connectorType;

  return (
    <>
      <title>{`Booking ${booking.reference} | EVShare`}</title>
      <p>
        <Link to="/bookings">My bookings</Link>
      </p>
      <div className={shared.head}>
        <h1 ref={headingRef} tabIndex={-1}>
          {formatPeriod(booking.localStart, booking.localEnd)}
        </h1>
        {booking.status === 'PENDING_PAYMENT' && !payable ? (
          <StatusBadge {...BOOKING_STATUS.EXPIRED} />
        ) : (
          <StatusBadge {...BOOKING_STATUS[booking.status]} />
        )}
      </div>
      <p role="status" className={shared.saved}>
        {message}
      </p>
      {outdated && (
        <p role="alert" className="alert">
          {outdated}
        </p>
      )}
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      <p>{explain(data)}</p>
      {(over || (booking.status === 'PENDING_PAYMENT' && !payable)) && (
        <p>
          <Link to={`/chargers/${booking.chargerId}`}>Book this charger again</Link>
        </p>
      )}

      {data.payBefore && payable && (
        <PaymentStep
          detail={data}
          payBefore={data.payBefore}
          onPaid={(paid) =>
            update(paid, paid.booking.status === 'CONFIRMED' ? 'Your payment arrived and your booking is confirmed.' : '')
          }
          onOutdated={(text) => {
            if (text) setOutdated(text);
            reload();
          }}
        />
      )}

      <div className={styles.columns}>
        <section className={shared.section} aria-labelledby="where">
          <h2 id="where">Charger</h2>
          <dl className={shared.facts}>
            <Fact term="Listing">
              <Link to={`/chargers/${booking.chargerId}`}>{booking.chargerName}</Link>
            </Fact>
            {site ? (
              <>
                <Fact term="Address">
                  {[
                    site.addressLine1,
                    site.addressLine2,
                    site.landmark && `Near ${site.landmark}`,
                    site.area,
                    [site.city, site.state, site.pinCode].filter(Boolean).join(', '),
                  ]
                    .filter(Boolean)
                    .join('\n')}
                </Fact>
                {site.latitude !== undefined && site.longitude !== undefined && (
                  <Fact term="Directions">
                    <a
                      href={`https://www.google.com/maps/dir/?api=1&destination=${site.latitude},${site.longitude}`}
                      target="_blank"
                      rel="noreferrer"
                    >
                      Open in Google Maps
                    </a>
                  </Fact>
                )}
                {site.accessInstructions && <Fact term="Getting in">{site.accessInstructions}</Fact>}
              </>
            ) : (
              <Fact term="Area">
                {[booking.area, booking.city].filter(Boolean).join(', ')}
                {payable && '\nYou get the exact address once the booking is confirmed.'}
              </Fact>
            )}
            <Fact term="Host">{data.hostName}</Fact>
            {data.hostPhone && (
              <Fact term="Host’s phone">
                <a href={`tel:${data.hostPhone}`}>{data.hostPhone}</a>
              </Fact>
            )}
            <Fact term="Vehicle">{[booking.vehicle, data.vehicleRegistration].filter(Boolean).join(', ')}</Fact>
            <Fact term="Connector">{shortName(connector)}</Fact>
            <Fact term="Booking reference">{booking.reference}</Fact>
          </dl>
        </section>

        <section className={shared.section} aria-labelledby="price">
          <h2 id="price">Price</h2>
          <PriceBreakdown items={data.priceItems} total={booking.totalAmount} currency={booking.currency} />
          {cancellable && <CancellationTerms policy={data.cancellationPolicy} />}
          {cancellable && (
            <div>
              <button type="button" className="button button-outline" onClick={() => setCancelling(true)}>
                Cancel booking
              </button>
            </div>
          )}
        </section>

        <section className={shared.section} aria-labelledby="history">
          <h2 id="history">History</h2>
          <ol className={styles.history}>
            {data.statusHistory.map(({ to, by, at, reason }, index) => (
              <li key={index}>
                <strong>{index === 0 ? 'Reserved' : BOOKING_STATUS[to].label}</strong>
                <span className="muted"> {formatMoment(at, booking.timeZone)}</span>
                {/* The system's own notes are for support, not for the driver. */}
                {by !== 'SYSTEM' && index > 0 && (
                  <p>
                    By {BY[by]}
                    {reason && `: ${reason}`}
                  </p>
                )}
              </li>
            ))}
          </ol>
        </section>
      </div>

      {cancelling && (
        <CancelDialog
          booking={booking}
          onClose={() => {
            setCancelling(false);
            reload(); // it may have been refused because the booking changed
          }}
          onCancelled={(next) => {
            setCancelling(false);
            update(next, 'Your booking has been cancelled.');
          }}
        />
      )}
    </>
  );
}

function Fact({ term, children }: { term: string; children: ReactNode }) {
  return (
    <div>
      <dt>{term}</dt>
      <dd>{children}</dd>
    </div>
  );
}
