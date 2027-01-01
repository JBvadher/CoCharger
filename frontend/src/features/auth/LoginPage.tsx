import { Link, Navigate, useLocation } from 'react-router';
import { login, useSession, type SessionEnd } from '../../api/session';
import Field from '../../components/Field';
import Form, { text } from '../../components/Form';
import styles from './AuthPage.module.css';
import { validateLogin } from './validation';

const ENDED_TEXT: Record<SessionEnd, string> = {
  logout: 'You have logged out.',
  expired: 'Your session has ended. Log in again to continue.',
  suspended: 'This account has been deactivated. Contact support if you think this is a mistake.',
};

export default function LoginPage() {
  const session = useSession();
  // Set by this app's own links and guards only, so it is always a page of this app.
  const state = useLocation().state as { from?: string; registered?: boolean } | null;

  if (session.status === 'authenticated') return <Navigate to={state?.from ?? '/dashboard'} replace />;

  const ended = session.status === 'anonymous' ? session.ended : undefined;
  const notice = state?.registered
    ? 'Your account is ready. Log in to use it.'
    : ended
      ? ENDED_TEXT[ended]
      : state?.from && 'Log in to open that page.';

  return (
    <div className={`container section ${styles.page}`}>
      <title>Log in | EVShare</title>
      <h1>Log in</h1>
      {notice && <p className="notice">{notice}</p>}
      <Form
        submitLabel="Log in"
        pendingLabel="Logging in…"
        validate={(data) => validateLogin(text(data, 'email'), String(data.get('password')))}
        onSubmit={(data) => login(text(data, 'email'), String(data.get('password')))}
      >
        {(errors) => (
          <>
            <Field label="Email" error={errors.email}>
              {(control) => <input {...control} type="email" name="email" autoComplete="username" maxLength={254} />}
            </Field>
            <Field label="Password" error={errors.password}>
              {(control) => (
                <input
                  {...control}
                  type="password"
                  name="password"
                  autoComplete="current-password"
                  maxLength={200}
                />
              )}
            </Field>
          </>
        )}
      </Form>
      <p>
        New to EVShare? <Link to="/register" state={{ from: state?.from }}>Sign up</Link>
      </p>
    </div>
  );
}
