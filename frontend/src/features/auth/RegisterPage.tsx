import { Link, Navigate, useLocation, useNavigate } from 'react-router';
import { ApiError } from '../../api/errors';
import { login, register, useSession, type Registration } from '../../api/session';
import Field from '../../components/Field';
import Form, { text } from '../../components/Form';
import styles from './AuthPage.module.css';
import { validateRegister } from './validation';

function readForm(data: FormData): Registration {
  return {
    fullName: text(data, 'fullName'),
    email: text(data, 'email'),
    password: String(data.get('password')),
    acceptTerms: data.has('acceptTerms'),
  };
}

export default function RegisterPage() {
  const session = useSession();
  const navigate = useNavigate();
  // The page to go on with, such as the charger that was being booked.
  const from = (useLocation().state as { from?: string } | null)?.from;

  if (session.status === 'authenticated') return <Navigate to={from ?? '/dashboard'} replace />;

  async function handleSubmit(data: FormData) {
    const registration = readForm(data);
    try {
      await register(registration);
    } catch (error) {
      if (error instanceof ApiError && error.code === 'EMAIL_ALREADY_REGISTERED') {
        throw new ApiError(error.status, {
          code: error.code,
          message: error.message,
          fieldErrors: [{ field: 'email', code: error.code, message: 'This email already has an account. Log in instead.' }],
        });
      }
      throw error;
    }
    try {
      await login(registration.email, registration.password);
    } catch {
      // The account exists now, so sending this form again could only fail.
      await navigate('/login', { replace: true, state: { registered: true, from } });
    }
  }

  return (
    <div className={`container section ${styles.page}`}>
      <title>Sign up | EVShare</title>
      <h1>Create your account</h1>
      <p>One account lets you book chargers and share your own.</p>
      <Form
        submitLabel="Sign up"
        pendingLabel="Creating your account…"
        validate={(data) => validateRegister(readForm(data))}
        onSubmit={handleSubmit}
      >
        {(errors) => (
          <>
            <Field label="Full name" error={errors.fullName}>
              {(control) => <input {...control} name="fullName" autoComplete="name" maxLength={100} />}
            </Field>
            <Field label="Email" error={errors.email}>
              {(control) => <input {...control} type="email" name="email" autoComplete="username" maxLength={254} />}
            </Field>
            <Field label="Password" hint="At least 8 characters, with a letter and a number." error={errors.password}>
              {(control) => <input {...control} type="password" name="password" autoComplete="new-password" />}
            </Field>
            <div>
              <label className={styles.terms}>
                <input
                  type="checkbox"
                  name="acceptTerms"
                  aria-invalid={Boolean(errors.acceptTerms)}
                  aria-describedby={errors.acceptTerms && 'terms-error'}
                />
                <span>I accept the EVShare Terms of Service and Privacy Policy</span>
              </label>
              {errors.acceptTerms && (
                <p id="terms-error" className={styles.termsError}>
                  {errors.acceptTerms}
                </p>
              )}
            </div>
          </>
        )}
      </Form>
      <p>
        Already have an account? <Link to="/login" state={{ from }}>Log in</Link>
      </p>
    </div>
  );
}
