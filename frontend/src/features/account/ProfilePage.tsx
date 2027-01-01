import { useOutletContext } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import type { SessionUser } from '../../api/session';
import { useApiData } from '../../api/useApiData';
import Field from '../../components/Field';
import Form, { text } from '../../components/Form';
import LoadError from '../../components/LoadError';
import { getProfile, updatePhone, updateProfile } from './api';
import styles from './account.module.css';
import { phoneError } from './validation';

const ROLE_LABELS = { DRIVER: 'Driver', HOST: 'Host', ADMIN: 'Administrator' };

export default function ProfilePage() {
  const user = useOutletContext<SessionUser>();
  const { data: profile, setData: setProfile, error, reload } = useApiData(getProfile);

  return (
    <>
      <title>Profile | EVShare</title>
      <h1>Profile</h1>
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {!profile && error === null && <p role="status">Loading your profile…</p>}
      {profile && (
        <>
          <dl className={styles.facts}>
            <div>
              <dt>Email</dt>
              <dd>
                {profile.email}
                <span className="muted"> ({user.emailVerified ? 'confirmed' : 'not confirmed yet'})</span>
              </dd>
            </div>
            <div>
              <dt>Account type</dt>
              <dd>{user.roles.map((role) => ROLE_LABELS[role]).join(', ')}</dd>
            </div>
          </dl>

          <section className={styles.section} aria-labelledby="personal">
            <h2 id="personal">Personal details</h2>
            <Form
              submitLabel="Save details"
              pendingLabel="Saving…"
              validate={(data) => ({ fullName: text(data, 'fullName') ? undefined : 'Enter your full name.' })}
              onSubmit={async (data) => {
                setProfile(await updateProfile(text(data, 'fullName'), text(data, 'city') || null));
                return 'Your details have been saved.';
              }}
            >
              {(errors) => (
                <>
                  <Field label="Full name" error={errors.fullName}>
                    {(control) => (
                      <input
                        {...control}
                        name="fullName"
                        autoComplete="name"
                        maxLength={100}
                        defaultValue={profile.fullName}
                      />
                    )}
                  </Field>
                  <Field label="City (optional)" error={errors.city}>
                    {(control) => (
                      <input
                        {...control}
                        name="city"
                        autoComplete="address-level2"
                        maxLength={100}
                        defaultValue={profile.city ?? ''}
                      />
                    )}
                  </Field>
                </>
              )}
            </Form>
          </section>

          <section className={styles.section} aria-labelledby="mobile">
            <h2 id="mobile">Mobile number</h2>
            <p>
              {profile.phone
                ? `${profile.phone} (${profile.phoneVerified ? 'verified' : 'not verified yet'})`
                : 'You haven’t added a mobile number.'}
            </p>
            <Form
              submitLabel="Save number"
              pendingLabel="Saving…"
              validate={(data) => ({ phone: phoneError(text(data, 'phone')) })}
              onSubmit={async (data) => {
                setProfile(await updatePhone(text(data, 'phone')));
                return 'Your mobile number has been saved.';
              }}
            >
              {(errors) => (
                <Field
                  label="Your number"
                  hint="Include the country code, for example +91 98765 43210. A changed number has to be verified again."
                  error={errors.phone}
                >
                  {(control) => (
                    <input
                      {...control}
                      type="tel"
                      name="phone"
                      autoComplete="tel"
                      maxLength={32}
                      defaultValue={profile.phone ?? ''}
                    />
                  )}
                </Field>
              )}
            </Form>
          </section>
        </>
      )}
    </>
  );
}
