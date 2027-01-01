import { useCallback } from 'react';
import { Link, useSearchParams } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import shared from '../../components/Page.module.css';
import Pager from '../../components/Pager';
import { getBookings } from './api';
import BookingList from './BookingList';
import styles from './BookingsPage.module.css';
import { ACTIVE_STATUSES } from './labels';

const PAGE_SIZE = 10;

const VIEWS = [
  {
    name: 'upcoming',
    label: 'Upcoming',
    query: `period=UPCOMING&status=${ACTIVE_STATUSES.join(',')}`,
    empty: 'You have no upcoming bookings.',
  },
  { name: 'past', label: 'Past', query: 'period=PAST', empty: 'You have no past bookings yet.' },
  // Also holds cancelled and expired bookings whose time has not come yet.
  { name: 'all', label: 'All', query: '', empty: 'You haven’t booked a charger yet.' },
] as const;
type View = (typeof VIEWS)[number];

export default function BookingsPage() {
  const [params, setParams] = useSearchParams();
  const view = VIEWS.find(({ name }) => name === params.get('show')) ?? VIEWS[0];
  const page = Math.max(1, Math.trunc(Number(params.get('page'))) || 1);

  return (
    <>
      <title>My bookings | EVShare</title>
      <div className={shared.head}>
        <h1>My bookings</h1>
        <Link to="/chargers" className="button">
          Find a charger
        </Link>
      </div>
      <nav aria-label="Bookings">
        <ul className={styles.views}>
          {VIEWS.map(({ name, label }) => (
            <li key={name}>
              <Link to={name === 'upcoming' ? '?' : `?show=${name}`} aria-current={name === view.name ? 'page' : undefined}>
                {label}
              </Link>
            </li>
          ))}
        </ul>
      </nav>
      {/* The key keeps one view's bookings from showing under another view's name. */}
      <Results
        key={`${view.name} ${page}`}
        view={view}
        page={page}
        onShow={(next) =>
          setParams({
            ...(view.name !== 'upcoming' && { show: view.name }),
            ...(next > 1 && { page: String(next) }),
          })
        }
      />
    </>
  );
}

function Results({ view, page, onShow }: { view: View; page: number; onShow: (page: number) => void }) {
  const load = useCallback(
    () => getBookings(`page=${page - 1}&size=${PAGE_SIZE}${view.query && `&${view.query}`}`),
    [view, page],
  );
  const { data, error, reload } = useApiData(load);

  if (error !== null) return <LoadError message={errorMessage(error)} onRetry={reload} />;
  if (!data) return <p role="status">Loading your bookings…</p>;
  return (
    <>
      {data.items.length > 0 ? (
        <BookingList bookings={data.items} />
      ) : (
        <p>{data.totalItems > 0 ? 'There are no more bookings on this page.' : view.empty}</p>
      )}
      <Pager page={Math.min(page, data.totalPages + 1)} totalPages={data.totalPages} onShow={onShow} />
    </>
  );
}
