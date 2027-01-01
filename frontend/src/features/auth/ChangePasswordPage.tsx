import { useOutletContext } from 'react-router';
import { apiSend } from '../../api/client';
import { acceptTokens, type AuthTokenResponse, type SessionUser } from '../../api/session';
import Field from '../../components/Field';
import Form from '../../components/Form';
import { validatePasswordChange } from './validation';

export default function ChangePasswordPage() {
  const user = useOutletContext<SessionUser>();

  return (
    <>
      <title>Password | EVShare</title>
      <h1>Change password</h1>
      <p>You stay logged in here. Every other device is logged out.</p>
      <Form
        submitLabel="Change password"
        pendingLabel="Changing…"
        resetOnSuccess
        validate={(data) =>
          validatePasswordChange(
            String(data.get('currentPassword')),
            String(data.get('newPassword')),
            String(data.get('confirmPassword')),
            user.email,
          )
        }
        onSubmit={async (data) => {
          // The old access token stops working, so the one in the answer replaces it.
          acceptTokens(
            await apiSend<AuthTokenResponse>('POST', '/users/me/password', {
              currentPassword: String(data.get('currentPassword')),
              newPassword: String(data.get('newPassword')),
            }),
          );
          return 'Your password has been changed.';
        }}
      >
        {(errors) => (
          <>
            {/* Tells password managers which account the new password belongs to. */}
            <input type="email" autoComplete="username" value={user.email} readOnly hidden />
            <Field label="Current password" error={errors.currentPassword}>
              {(control) => (
                <input
                  {...control}
                  type="password"
                  name="currentPassword"
                  autoComplete="current-password"
                  maxLength={200}
                />
              )}
            </Field>
            <Field
              label="New password"
              hint="At least 8 characters, with a letter and a number."
              error={errors.newPassword}
            >
              {(control) => <input {...control} type="password" name="newPassword" autoComplete="new-password" />}
            </Field>
            <Field label="Repeat new password" error={errors.confirmPassword}>
              {(control) => <input {...control} type="password" name="confirmPassword" autoComplete="new-password" />}
            </Field>
          </>
        )}
      </Form>
    </>
  );
}
