import { useCallback, useRef, useState } from 'react';
import { Link, useNavigate, useParams } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import NotFoundPage from '../../app/NotFoundPage';
import LoadError from '../../components/LoadError';
import { useUnsavedWarning } from '../../lib/unsavedChanges';
import { getListing, type Listing } from './api';
import ApprovalProgress from './ApprovalProgress';
import AvailabilityStep from './AvailabilityStep';
import styles from '../../components/Page.module.css';
import { LISTING_STATUS, LISTING_STEPS } from './labels';
import ListingActions from './ListingActions';
import { AmenitiesStep, BasicsStep, LocationStep, PriceStep, SpecificationsStep } from './ListingForms';
import ListingOverview from './ListingOverview';
import PhotosStep from './PhotosStep';
import StatusBadge from '../../components/StatusBadge';
import StepNav from './StepNav';

/** One listing: its status, every step of the form, and the overview with the submission. */
export default function ListingPage() {
  const { chargerId = '', step } = useParams();
  const known = step === undefined || LISTING_STEPS.some(({ id }) => id === step);
  if (!/^[1-9][0-9]{0,15}$/.test(chargerId) || !known) return <NotFoundPage />;
  return <ListingEditor key={chargerId} id={Number(chargerId)} stepId={step} />;
}

function ListingEditor({ id, stepId }: { id: number; stepId: string | undefined }) {
  const load = useCallback(() => getListing(id), [id]);
  const { data: listing, setData: setListing, error, reload } = useApiData(load);
  const [message, setMessage] = useState('');
  const headingRef = useRef<HTMLHeadingElement>(null);
  const navigate = useNavigate();
  useUnsavedWarning();

  if (error !== null) return <LoadError message={errorMessage(error)} onRetry={reload} />;
  if (!listing) return <p role="status">Loading the listing…</p>;

  const base = `/host/chargers/${id}`;
  const { status } = listing;
  const draft = status === 'DRAFT' || status === 'REJECTED';
  const live = status === 'APPROVED' || status === 'PUBLISHED' || status === 'PAUSED';
  // Blocked dates and closing work in every status except archived; the other steps need an editable listing.
  const steps = LISTING_STEPS.filter((step) => draft || live || (step.id === 'availability' && status !== 'ARCHIVED')).map(
    (step) => ({
      ...step,
      to: `${base}/${step.id}`,
      done: !step.needs.some((field) => listing.missingFields.includes(field)),
    }),
  );
  const open = steps.find((step) => step.id === stepId);

  /** Drafts move on to the next step. A listing that was approved stays open, unless it went back to review. */
  function handleSaved(saved: Listing): string | void {
    setListing(saved);
    setMessage('');
    if (draft) {
      const next = steps[steps.indexOf(open!) + 1];
      void navigate(next ? next.to : base);
      return;
    }
    if (saved.status === 'SUBMITTED') {
      announce('Your changes are saved. Because they affect what was approved, EVShare reviews the listing again.');
      return;
    }
    return 'Your changes have been saved.';
  }

  function announce(text: string) {
    setMessage(text);
    void navigate(base);
    headingRef.current?.focus();
    window.scrollTo(0, 0);
  }

  const stepProps = {
    listing,
    submitLabel: draft ? 'Save and continue' : 'Save changes',
    onSaved: handleSaved,
  };
  const reason = status === 'REJECTED' ? listing.rejectionReason : status === 'SUSPENDED' ? listing.suspensionReason : '';
  return (
    <>
      <title>{`${listing.name} | EVShare`}</title>
      <p>
        <Link to="/host/chargers">My chargers</Link>
      </p>
      <div className={styles.head}>
        <h1 ref={headingRef} tabIndex={-1}>
          {listing.name}
        </h1>
        <StatusBadge {...LISTING_STATUS[status]} />
      </div>
      <p role="status" className={styles.saved}>
        {message}
      </p>
      <ApprovalProgress status={status} />
      <p>{LISTING_STATUS[status].text}</p>
      {reason && (
        <p className={styles.reason}>
          <strong>Reason from EVShare</strong>
          {reason}
        </p>
      )}
      <div className={styles.withSteps}>
        {steps.length > 0 && (
          <StepNav
            label="Listing steps"
            steps={steps}
            current={open ? open.to : base}
            progress={draft}
            last={{ to: base, label: draft ? 'Check and submit' : 'Overview' }}
          />
        )}
        <section className={styles.content} key={open?.id} aria-labelledby="step-title">
          <h2 id="step-title">{open ? open.label : draft ? 'Check and submit' : 'Overview'}</h2>
          {live && (open?.id === 'location' || open?.id === 'specifications') && (
            <p className="notice">
              {open.id === 'location'
                ? 'If you change the address or position, '
                : 'If you change the type, connectors or power, '}
              EVShare reviews the listing again. It is offline until it is approved and you go live again.
            </p>
          )}
          {open?.id === 'basics' && <BasicsStep {...stepProps} />}
          {open?.id === 'location' && <LocationStep {...stepProps} />}
          {open?.id === 'specifications' && <SpecificationsStep {...stepProps} />}
          {open?.id === 'amenities' && <AmenitiesStep {...stepProps} />}
          {open?.id === 'price' && <PriceStep {...stepProps} />}
          {open?.id === 'photos' && (
            <>
              <PhotosStep listing={listing} onChange={setListing} />
              {draft && listing.photos.length > 0 && (
                <div>
                  <Link to={`${base}/availability`} className="button">
                    Continue
                  </Link>
                </div>
              )}
            </>
          )}
          {open?.id === 'availability' && (
            <AvailabilityStep
              listing={listing}
              editable={draft || live}
              submitLabel={stepProps.submitLabel}
              onScheduleSaved={async () => handleSaved(await getListing(id))}
            />
          )}
          {!open && (
            <>
              <ListingOverview
                listing={listing}
                missing={steps.filter(({ done }) => !done)}
                onSubmitted={(submitted) => {
                  setListing(submitted);
                  announce('Your listing has been submitted for approval.');
                }}
              />
              <ListingActions
                listing={listing}
                onDone={(changed, done) => {
                  setListing(changed);
                  announce(done);
                }}
              />
            </>
          )}
        </section>
      </div>
    </>
  );
}
