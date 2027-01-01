import type { Registration } from '../../api/session';
import type { FieldErrors } from '../../components/Form';

// Quick checks for the visitor's benefit. The backend validates again (BR-ACC-01, BR-ACC-02).

function emailError(email: string): string | undefined {
  if (!email) return 'Enter your email address.';
  return /^[^\s@]+@[^\s@]+$/.test(email) ? undefined : 'Enter an email address like name@example.com.';
}

export function passwordError(password: string, email: string): string | undefined {
  const acceptable =
    password.length >= 8 &&
    new TextEncoder().encode(password).length <= 72 &&
    /\p{L}/u.test(password) &&
    /\p{Nd}/u.test(password);
  if (!acceptable) return 'Use 8 to 72 characters with at least one letter and one number.';
  return password.trim().toLowerCase() === email.toLowerCase()
    ? 'Your password can’t be your email address.'
    : undefined;
}

export function validateLogin(email: string, password: string): FieldErrors {
  return { email: emailError(email), password: password ? undefined : 'Enter your password.' };
}

export function validateRegister({ fullName, email, password, acceptTerms }: Registration): FieldErrors {
  return {
    fullName: fullName ? undefined : 'Enter your full name.',
    email: emailError(email),
    password: passwordError(password, email),
    acceptTerms: acceptTerms ? undefined : 'Accept the terms to create an account.',
  };
}

export function validatePasswordChange(
  currentPassword: string,
  newPassword: string,
  confirmPassword: string,
  email: string,
): FieldErrors {
  return {
    currentPassword: currentPassword ? undefined : 'Enter your current password.',
    newPassword:
      passwordError(newPassword, email) ??
      (newPassword === currentPassword ? 'Choose a password that differs from your current one.' : undefined),
    confirmPassword: confirmPassword === newPassword ? undefined : 'The two new passwords don’t match.',
  };
}
