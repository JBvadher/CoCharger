import { Link, useOutletContext } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import type { SessionUser } from '../../api/session';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import shared from '../../components/Page.module.css';
import { formatPeriod } from '../../lib/localTime';
import { getProfile } from '../account/api';
import { getVehicles, vehicleName } from '../vehicles/api';
import { getBookings } from './api';
import BookingList from './BookingList';
import { ACTIVE_STATUSES } from './labels';

const SHOWN = 3;

async function load() {
  const [profile, vehicles, unpaid, upcoming, past] = await Promise.all([
    getProfile(),
    getVehicles(),
    getBookings('period=UPCOMING&status=PENDING_PAYMENT'),
    getBookings(
      `period=UPCOMING&status=${ACTIVE_STATUSES.filter((s) => s !== 'PENDING_PAYMENT').join(',')}&size=${SHOWN}`,
    ),
    getBookings(`period=PAST&size=${SHOWN}`),
  ]);
  return { profile, vehicles, unpaid, upcoming, past };
}

/** Start page of a driver: what needs doing, what comes next. */
export default function DashboardPage() {
  const user = useOutletContext<SessionUser>();
  const { data, error, reload } = useApiData(load);

  return (
    <>
      <title>Dashboard | EVShare</title>
      <div className={shared.head}>
        <h1>{data ? `Hello, ${data.profile.fullName.split(' ')[0]}` : 'Dashboard'}</h1>
        <Link to="/chargers" className="button">
          Find a charger
        </Link>
      </div>
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {!data && error === null && <p role="status">Loading your dashboard…</p>}
      {data && (
        <>
          {(data.unpaid.items.length > 0 || data.vehicles.length === 0 || !data.profile.phone || !user.emailVerified) && (
            <section className={shared.section} aria-labelledby="to-do">
              <h2 id="to-do">Needs your attention</h2>
              <ul className={shared.rows}>
                {data.unpaid.items.map((booking) => (
                  <li key={booking.reference}>
                    <div className={shared.rowText}>
                      <strong>Pay for {booking.chargerName}</strong>
                      <p className="muted">
                        {formatPeriod(booking.localStart, booking.localEnd)}. The time is held only for a few minutes.
                      </p>
                    </div>
                    <Link to={`/bookings/${booking.reference}`} aria-label={`Go to payment for ${booking.chargerName}`}>
                      Go to payment
                    </Link>
                  </li>
                ))}
                {!user.emailVerified && (
                  <li>
                    <div className={shared.rowText}>
                      <strong>Your email is not confirmed</strong>
                      <p className="muted">You can book once {user.email} is confirmed.</p>
                    </div>
                  </li>
                )}
                {!data.profile.phone && (
                  <li>
                    <div className={shared.rowText}>
                      <strong>Add your mobile number</strong>
                      <p className="muted">You need one to book. A host sees it only for a confirmed booking.</p>
                    </div>
                    <Link to="/account/profile">Add number</Link>
                  </li>
                )}
                {data.vehicles.length === 0 && (
                  <li>
                    <div className={shared.rowText}>
                      <strong>Add your vehicle</strong>
                      <p className="muted">You need one to book, so EVShare can check that the charger fits.</p>
                    </div>
                    <Link to="/vehicles">Add vehicle</Link>
                  </li>
                )}
              </ul>
            </section>
          )}

          <section className={shared.section} aria-labelledby="upcoming">
            <h2 id="upcoming">Upcoming bookings</h2>
            {data.upcoming.items.length > 0 ? (
              <BookingList bookings={data.upcoming.items} />
            ) : (
              <p>You have no confirmed bookings ahead.</p>
            )}
            {data.upcoming.totalItems > SHOWN && (
              <p>
                <Link to="/bookings">See all {data.upcoming.totalItems} upcoming bookings</Link>
              </p>
            )}
          </section>

          {data.past.items.length > 0 && (
            <section className={shared.section} aria-labelledby="past">
              <h2 id="past">Past bookings</h2>
              <BookingList bookings={data.past.items} />
              <p>
                <Link to="/bookings?show=past">See all past bookings</Link>
              </p>
            </section>
          )}

          {data.vehicles.length > 0 && (
            <section className={shared.section} aria-labelledby="vehicles">
              <h2 id="vehicles">Your vehicles</h2>
              <p>{data.vehicles.map(vehicleName).join(', ')}</p>
              <p>
                <Link to="/vehicles">Manage vehicles</Link>
              </p>
            </section>
          )}
        </>
      )}
    </>
  );
}
