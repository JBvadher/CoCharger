import { Link } from 'react-router';
import Field from '../../components/Field';
import AuthForm from './AuthForm';
import styles from './AuthForm.module.css';
import { validateRegister } from './validation';

export default function RegisterPage() {
  return (
    <>
      <title>Sign up | EVShare</title>
      <AuthForm
        title="Create your account"
        notice="Accounts are not open yet. You can look at this form, but it won’t create an account. One account will let you book chargers and share your own."
        submitLabel="Sign up"
        validate={(data) =>
          validateRegister({
            fullName: String(data.get('fullName')).trim(),
            email: String(data.get('email')).trim(),
            password: String(data.get('password')),
            acceptTerms: data.has('acceptTerms'),
          })
        }
        footer={
          <>
            Already have an account? <Link to="/login">Log in</Link>
          </>
        }
      >
        {(errors) => (
          <>
            <Field label="Full name" error={errors.fullName}>
              {(control) => <input {...control} name="fullName" autoComplete="name" maxLength={100} />}
            </Field>
            <Field label="Email" error={errors.email}>
              {(control) => <input {...control} type="email" name="email" autoComplete="email" maxLength={254} />}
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
      </AuthForm>
    </>
  );
}
