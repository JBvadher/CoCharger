import { useState } from 'react';
import { Link, useNavigate, useOutletContext, useParams } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import { refreshSession, type SessionUser } from '../../api/session';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import { useUnsavedWarning } from '../../lib/unsavedChanges';
import { getProfile } from '../account/api';
import { becomeHost, getOnboarding, saveHostProfile, submitOnboarding, type Onboarding, type OnboardingStep } from './api';
import styles from '../../components/Page.module.css';
import { HOST_STATUS } from './labels';
import {
  AddressStep,
  AgreementStep,
  BankAccountStep,
  DocumentStep,
  HostProfileFields,
  ProfileStep,
} from './OnboardingForms';
import StatusBadge from '../../components/StatusBadge';
import StepNav from './StepNav';

const STEPS: Partial<Record<OnboardingStep, { id: string; label: string }>> = {
  HOST_PROFILE: { id: 'profile', label: 'Host profile' },
  BUSINESS_DETAILS: { id: 'address', label: 'Address' },
  IDENTITY_DOCUMENT: { id: 'identity', label: 'Identity document' },
  BUSINESS_DOCUMENT: { id: 'business-document', label: 'Business document' },
  PAYOUT_DETAILS: { id: 'bank-account', label: 'Bank account' },
  HOST_AGREEMENT: { id: 'agreement', label: 'Host Agreement' },
};
const BASE = '/host/onboarding';
const pathOf = (id: string) => `${BASE}/${id}`;

export default function OnboardingPage() {
  const user = useOutletContext<SessionUser>();
  return (
    <>
      <title>Host verification | EVShare</title>
      {user.roles.includes('HOST') ? <HostOnboarding /> : <StartHosting user={user} />}
    </>
  );
}

/** A driver account becomes a host account; nothing else about it changes. */
function StartHosting({ user }: { user: SessionUser }) {
  const { data: profile, error, reload } = useApiData(getProfile);

  return (
    <div className={styles.content}>
      <h1>Become a host</h1>
      <p>
        You keep this account and can still book chargers. First tell us who is hosting; then you add your details and
        EVShare checks them.
      </p>
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {!profile && error === null && <p role="status">Loading your profile…</p>}
      {profile && (!user.emailVerified || !profile.phone) && (
        <div className="notice">
          <p>Before you can host:</p>
          <ul>
            {!user.emailVerified && <li>Confirm your email address {user.email}.</li>}
            {!profile.phone && (
              <li>
                <Link to="/account/profile">Add your mobile number</Link> to your profile.
              </li>
            )}
          </ul>
        </div>
      )}
      {profile?.phone && user.emailVerified && (
        <HostProfileFields
          submitLabel="Start hosting"
          pendingLabel="Setting up…"
          onSubmit={async (input) => {
            await becomeHost(input);
            // The session still has the old roles. With the new ones this page shows the next steps.
            await refreshSession();
          }}
        />
      )}
    </div>
  );
}

function HostOnboarding() {
  const { data: onboarding, setData: setOnboarding, error, reload } = useApiData(getOnboarding);

  if (error !== null) return <LoadError message={errorMessage(error)} onRetry={reload} />;
  if (!onboarding) return <p role="status">Loading your host details…</p>;

  const status = HOST_STATUS[onboarding.status];
  const editable = onboarding.status === 'DRAFT' || onboarding.status === 'REJECTED';
  const reason = onboarding.status === 'REJECTED' ? onboarding.rejectionReason : onboarding.suspensionReason;
  return (
    <>
      <div className={styles.head}>
        <h1>Host verification</h1>
        <StatusBadge {...status} />
      </div>
      <p>{status.text}</p>
      {(onboarding.status === 'REJECTED' || onboarding.status === 'SUSPENDED') && reason && (
        <p className={styles.reason}>
          <strong>Reason from EVShare</strong>
          {reason}
        </p>
      )}
      {editable && <OnboardingSteps onboarding={onboarding} onChange={setOnboarding} />}
      {onboarding.status === 'VERIFIED' && <VerifiedHost onboarding={onboarding} onChange={setOnboarding} />}
    </>
  );
}

interface Props {
  onboarding: Onboarding;
  onChange: (next: Onboarding) => void;
}

function OnboardingSteps({ onboarding, onChange }: Props) {
  const { step: openId } = useParams();
  const navigate = useNavigate();
  const [sending, setSending] = useState(false);
  const [failure, setFailure] = useState('');
  useUnsavedWarning();

  const steps = onboarding.progress.steps.flatMap(({ step, complete }) => {
    const known = STEPS[step];
    return known ? [{ step, done: complete, to: pathOf(known.id), ...known }] : [];
  });
  const open = steps.find(({ id }) => id === openId) ?? null;

  function handleSaved(saved: Onboarding) {
    onChange(saved);
    // Changing the host type adds or removes the business document, so the saved state decides what is next.
    const order = saved.progress.steps.flatMap(({ step }) => STEPS[step]?.id ?? []);
    const next = order[order.indexOf(open!.id) + 1];
    void navigate(next ? pathOf(next) : BASE);
  }

  async function handleSubmit() {
    if (sending) return;
    setSending(true);
    setFailure('');
    try {
      onChange(await submitOnboarding());
      window.scrollTo(0, 0);
    } catch (reason) {
      setFailure(errorMessage(reason));
      setSending(false);
    }
  }

  const stepProps = { onboarding, onSaved: handleSaved };
  return (
    <div className={styles.withSteps}>
      <StepNav
        label="Host verification steps"
        steps={steps}
        current={open ? open.to : BASE}
        progress
        last={{ to: BASE, label: 'Check and submit' }}
      />
      <section className={styles.content} key={open?.id} aria-labelledby="step-title">
        <h2 id="step-title">{open ? open.label : 'Check and submit'}</h2>
        {open?.step === 'HOST_PROFILE' && <ProfileStep {...stepProps} />}
        {open?.step === 'BUSINESS_DETAILS' && <AddressStep {...stepProps} />}
        {open?.step === 'IDENTITY_DOCUMENT' && <DocumentStep {...stepProps} kind="IDENTITY" />}
        {open?.step === 'BUSINESS_DOCUMENT' && <DocumentStep {...stepProps} kind="BUSINESS_REGISTRATION" />}
        {open?.step === 'PAYOUT_DETAILS' && <BankAccountStep {...stepProps} />}
        {open?.step === 'HOST_AGREEMENT' && <AgreementStep {...stepProps} />}
        {!open && (
          <>
            {onboarding.progress.canSubmit ? (
              <p>Everything is filled in. After you submit, you can’t change your details until EVShare has decided.</p>
            ) : (
              <>
                <p>Still to do:</p>
                <ul>
                  {steps
                    .filter(({ done }) => !done)
                    .map(({ to, label }) => (
                      <li key={to}>
                        <Link to={to}>{label}</Link>
                      </li>
                    ))}
                </ul>
              </>
            )}
            {failure && (
              <p role="alert" className="alert">
                {failure}
              </p>
            )}
            {onboarding.progress.canSubmit && (
              <div>
                <button type="button" className="button" aria-disabled={sending} onClick={() => void handleSubmit()}>
                  {sending ? 'Submitting…' : 'Submit for verification'}
                </button>
              </div>
            )}
          </>
        )}
      </section>
    </div>
  );
}

function VerifiedHost({ onboarding, onChange }: Props) {
  return (
    <div className={styles.content}>
      <div>
        <Link to="/host/chargers/new" className="button">
          Add a charger
        </Link>
      </div>
      {!onboarding.agreement.upToDate && (
        <section className={styles.section} aria-labelledby="agreement">
          <h2 id="agreement">New Host Agreement</h2>
          <AgreementStep onboarding={onboarding} onSaved={onChange} />
        </section>
      )}
      <section className={styles.section} aria-labelledby="host-profile">
        <h2 id="host-profile">Host profile</h2>
        <HostProfileFields
          submitLabel="Save profile"
          pendingLabel="Saving…"
          initial={onboarding}
          fixedType={onboarding.hostType}
          onSubmit={async (input) => {
            onChange(await saveHostProfile(input));
            return 'Your host profile has been saved.';
          }}
        />
      </section>
    </div>
  );
}
