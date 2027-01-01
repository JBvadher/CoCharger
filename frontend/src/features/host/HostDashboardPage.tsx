import { Link } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import { getAllListings, getListing, getOnboarding, type ListingStatus } from './api';
import styles from './HostDashboardPage.module.css';
import shared from '../../components/Page.module.css';
import { HOST_STATUS } from './labels';
import StatusBadge from '../../components/StatusBadge';

async function load() {
  const [host, { items }] = await Promise.all([getOnboarding(), getAllListings()]);
  // The list has no rejection reasons, so those listings are read one by one.
  const rejected = await Promise.all(items.filter(({ status }) => status === 'REJECTED').map(({ id }) => getListing(id)));
  return { host, listings: items, rejected };
}

const COUNTS: { label: string; statuses: ListingStatus[] }[] = [
  { label: 'Live', statuses: ['PUBLISHED'] },
  { label: 'With EVShare for review', statuses: ['SUBMITTED', 'UNDER_REVIEW'] },
  { label: 'Changes needed', statuses: ['REJECTED'] },
  { label: 'Drafts', statuses: ['DRAFT'] },
];

export default function HostDashboardPage() {
  const { data, error, reload } = useApiData(load);
  const verified = data?.host.status === 'VERIFIED';
  const ofStatus = (...statuses: ListingStatus[]) =>
    data ? data.listings.filter(({ status }) => statuses.includes(status)) : [];
  const ready = ofStatus('APPROVED');
  const drafts = ofStatus('DRAFT');
  const suspended = ofStatus('SUSPENDED');

  return (
    <>
      <title>Hosting | EVShare</title>
      <div className={shared.head}>
        <h1>Hosting</h1>
        {verified && (
          <Link to="/host/chargers/new" className="button">
            Add a charger
          </Link>
        )}
      </div>
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {!data && error === null && <p role="status">Loading your hosting overview…</p>}
      {data && (
        <>
          {!verified && (
            <section className={styles.status} aria-labelledby="verification">
              <div className={shared.head}>
                <h2 id="verification">Host verification</h2>
                <StatusBadge {...HOST_STATUS[data.host.status]} />
              </div>
              <p>{HOST_STATUS[data.host.status].text}</p>
              <p>
                <Link to="/host/onboarding" className="button">
                  {data.host.status === 'DRAFT'
                    ? 'Continue verification'
                    : data.host.status === 'REJECTED'
                      ? 'See why and resubmit'
                      : 'View verification'}
                </Link>
              </p>
            </section>
          )}

          {data.listings.length > 0 && (
            <dl className={styles.counts}>
              {COUNTS.map(({ label, statuses }) => (
                <div key={label}>
                  <dt>{label}</dt>
                  <dd>{ofStatus(...statuses).length}</dd>
                </div>
              ))}
            </dl>
          )}

          {verified && data.listings.length === 0 && (
            <p>You have no chargers listed. You can save a draft and finish it later.</p>
          )}

          {data.rejected.length + ready.length + drafts.length + suspended.length > 0 && (
            <section className={shared.section} aria-labelledby="to-do">
              <h2 id="to-do">Needs your attention</h2>
              <ul className={shared.rows}>
                {data.rejected.map((listing) => (
                  <li key={listing.id}>
                    <div className={styles.task}>
                      <strong>{listing.name}</strong>
                      <p>Not approved: {listing.rejectionReason}</p>
                    </div>
                    <Link to={`/host/chargers/${listing.id}`} aria-label={`Fix and resubmit ${listing.name}`}>
                      Fix and resubmit
                    </Link>
                  </li>
                ))}
                {suspended.map(({ id, name }) => (
                  <li key={id}>
                    <div className={styles.task}>
                      <strong>{name}</strong>
                      <p>Suspended by EVShare.</p>
                    </div>
                    <Link to={`/host/chargers/${id}`} aria-label={`See why ${name} is suspended`}>
                      See why
                    </Link>
                  </li>
                ))}
                {ready.map(({ id, name }) => (
                  <li key={id}>
                    <div className={styles.task}>
                      <strong>{name}</strong>
                      <p>Approved. Go live to take bookings.</p>
                    </div>
                    <Link to={`/host/chargers/${id}`} aria-label={`Go live with ${name}`}>
                      Go live
                    </Link>
                  </li>
                ))}
                {drafts.map(({ id, name }) => (
                  <li key={id}>
                    <div className={styles.task}>
                      <strong>{name}</strong>
                      <p>Draft, not submitted yet.</p>
                    </div>
                    <Link to={`/host/chargers/${id}`} aria-label={`Finish ${name}`}>
                      Finish it
                    </Link>
                  </li>
                ))}
              </ul>
            </section>
          )}
          {data.listings.length > 0 && (
            <p>
              <Link to="/host/chargers">See all your chargers</Link>
            </p>
          )}
        </>
      )}
    </>
  );
}
