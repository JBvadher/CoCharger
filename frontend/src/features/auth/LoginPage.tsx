import { Link } from 'react-router';
import Field from '../../components/Field';
import AuthForm from './AuthForm';
import { validateLogin } from './validation';

export default function LoginPage() {
  return (
    <>
      <title>Log in | EVShare</title>
      <AuthForm
        title="Log in"
        notice="Accounts are not open yet. You can look at this form, but it won’t log you in."
        submitLabel="Log in"
        validate={(data) => validateLogin(String(data.get('email')).trim(), String(data.get('password')))}
        footer={
          <>
            New to EVShare? <Link to="/register">Sign up</Link>
          </>
        }
      >
        {(errors) => (
          <>
            <Field label="Email" error={errors.email}>
              {(control) => <input {...control} type="email" name="email" autoComplete="email" maxLength={254} />}
            </Field>
            <Field label="Password" error={errors.password}>
              {(control) => <input {...control} type="password" name="password" autoComplete="current-password" />}
            </Field>
          </>
        )}
      </AuthForm>
    </>
  );
}
