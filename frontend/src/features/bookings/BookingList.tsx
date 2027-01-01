import { Link } from 'react-router';
import shared from '../../components/Page.module.css';
import StatusBadge from '../../components/StatusBadge';
import { formatMoney } from '../../lib/formatMoney';
import { formatPeriod } from '../../lib/localTime';
import type { Booking } from './api';
import { BOOKING_STATUS } from './labels';

export default function BookingList({ bookings }: { bookings: Booking[] }) {
  return (
    <ul className={shared.rows}>
      {bookings.map((booking) => (
        <li key={booking.reference}>
          <div className={shared.rowText}>
            <h3 className={shared.rowTitle}>
              <Link to={`/bookings/${booking.reference}`}>{formatPeriod(booking.localStart, booking.localEnd)}</Link>
            </h3>
            <p>{booking.chargerName}</p>
            <p className="muted">
              {[
                [booking.area, booking.city].filter(Boolean).join(', '),
                booking.vehicle,
                formatMoney(booking.totalAmount, booking.currency),
              ]
                .filter(Boolean)
                .join(' · ')}
            </p>
          </div>
          <StatusBadge {...BOOKING_STATUS[booking.status]} />
        </li>
      ))}
    </ul>
  );
}
