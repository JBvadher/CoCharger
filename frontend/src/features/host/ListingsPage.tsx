import { useCallback, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import { formatMoney } from '../../lib/formatMoney';
import { getListings, LISTING_STATUSES } from './api';
import HostPhoto from './HostPhoto';
import shared from './host.module.css';
import { LISTING_STATUS } from './labels';
import ListingActions from './ListingActions';
import styles from './ListingsPage.module.css';
import StatusBadge from './StatusBadge';

const PAGE_SIZE = 10;

export default function ListingsPage() {
  const [params, setParams] = useSearchParams();
  const status = LISTING_STATUSES.find((known) => known === params.get('status')) ?? '';
  const page = Math.max(1, Math.trunc(Number(params.get('page'))) || 1);
  const load = useCallback(
    () => getListings(`?page=${page - 1}&size=${PAGE_SIZE}${status && `&status=${status}`}`),
    [page, status],
  );
  const { data, error, reload } = useApiData(load);
  const [message, setMessage] = useState('');
  const headingRef = useRef<HTMLHeadingElement>(null);

  const show = (nextStatus: string, nextPage: number) => {
    setMessage('');
    setParams({ ...(nextStatus && { status: nextStatus }), ...(nextPage > 1 && { page: String(nextPage) }) });
  };

  return (
    <>
      <title>My chargers | EVShare</title>
      <div className={shared.head}>
        <h1 ref={headingRef} tabIndex={-1}>
          My chargers
        </h1>
        <Link to="/host/chargers/new" className="button">
          Add a charger
        </Link>
      </div>
      <p role="status" className={shared.saved}>
        {message}
      </p>
      <label className={styles.filter}>
        Status
        <select value={status} onChange={(event) => show(event.target.value, 1)}>
          <option value="">All except archived</option>
          {LISTING_STATUSES.map((value) => (
            <option key={value} value={value}>
              {LISTING_STATUS[value].label}
            </option>
          ))}
        </select>
      </label>
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {!data && error === null && <p role="status">Loading your chargers…</p>}
      {data && error === null && data.items.length === 0 && (
        <p>{status ? 'None of your chargers has this status.' : 'You haven’t listed a charger yet.'}</p>
      )}
      {data && error === null && data.items.length > 0 && (
        <table className={styles.table}>
          <thead>
            <tr>
              <th scope="col">Charger</th>
              <th scope="col">Status</th>
              <th scope="col">Price</th>
              <th scope="col">Last changed</th>
              <th scope="col">Actions</th>
            </tr>
          </thead>
          <tbody>
            {data.items.map((listing) => (
              <tr key={listing.id}>
                <th scope="row">
                  <div className={styles.charger}>
                    <div className={styles.thumb}>
                      <HostPhoto key={listing.coverPhotoId} listingId={listing.id} photoId={listing.coverPhotoId} alt="" />
                    </div>
                    <div>
                      <Link to={`/host/chargers/${listing.id}`}>{listing.name}</Link>
                      <p>
                        {[
                          [listing.locality, listing.city].filter(Boolean).join(', '),
                          listing.chargerType && `${listing.chargerType} ${listing.powerKw ?? ''}${listing.powerKw ? ' kW' : ''}`,
                        ]
                          .filter(Boolean)
                          .join(' · ')}
                      </p>
                    </div>
                  </div>
                </th>
                <td data-label="Status">
                  <StatusBadge {...LISTING_STATUS[listing.status]} />
                  {listing.status === 'REJECTED' && (
                    <p>
                      <Link to={`/host/chargers/${listing.id}`} aria-label={`See why ${listing.name} was not approved`}>
                        See why
                      </Link>
                    </p>
                  )}
                </td>
                <td data-label="Price">
                  {listing.hourlyRate === undefined
                    ? 'Not set'
                    : `${formatMoney(listing.hourlyRate, listing.currency)} per hour`}
                </td>
                <td data-label="Last changed">
                  {new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium' }).format(new Date(listing.updatedAt))}
                </td>
                <td data-label="Actions">
                  <ListingActions
                    listing={listing}
                    onDone={(_, done) => {
                      setMessage(done);
                      reload();
                      headingRef.current?.focus();
                    }}
                  />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      )}
      {data && data.totalPages > 1 && (
        <nav aria-label="Pages" className={shared.actions}>
          <button
            type="button"
            className="button button-outline"
            disabled={page <= 1}
            onClick={() => show(status, page - 1)}
          >
            Previous
          </button>
          <span>
            Page {page} of {data.totalPages}
          </span>
          <button
            type="button"
            className="button button-outline"
            disabled={page >= data.totalPages}
            onClick={() => show(status, page + 1)}
          >
            Next
          </button>
        </nav>
      )}
    </>
  );
}
