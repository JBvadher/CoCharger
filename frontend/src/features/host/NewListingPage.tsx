import { Link, useNavigate } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import { useUnsavedWarning } from '../../lib/unsavedChanges';
import { getOnboarding } from './api';
import styles from '../../components/Page.module.css';
import { LISTING_STEPS } from './labels';
import { BasicsStep } from './ListingForms';

export default function NewListingPage() {
  const { data: host, error, reload } = useApiData(getOnboarding);
  const navigate = useNavigate();
  useUnsavedWarning();

  return (
    <div className={styles.content}>
      <title>Add a charger | EVShare</title>
      <h1>Add a charger</h1>
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {!host && error === null && <p role="status">Checking your host account…</p>}
      {host && host.status !== 'VERIFIED' && (
        <>
          <p>You can list a charger once EVShare has verified you as a host.</p>
          <p>
            <Link to="/host/onboarding">Go to your host verification</Link>
          </p>
        </>
      )}
      {host?.status === 'VERIFIED' && (
        <>
          <p>
            Step 1 of {LISTING_STEPS.length}. This saves a draft only you can see. You can stop after any step and continue
            later.
          </p>
          <BasicsStep
            listing={null}
            submitLabel="Save and continue"
            onSaved={({ id }) => void navigate(`/host/chargers/${id}/${LISTING_STEPS[1]!.id}`, { replace: true })}
          />
        </>
      )}
    </div>
  );
}
