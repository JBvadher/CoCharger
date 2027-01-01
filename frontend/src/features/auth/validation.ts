/** Quick checks for the visitor's benefit. The backend validates again (BR-ACC-01, BR-ACC-02). */
export type FieldErrors = Partial<Record<'fullName' | 'email' | 'password' | 'acceptTerms', string>>;

export interface RegisterValues {
  fullName: string;
  email: string;
  password: string;
  acceptTerms: boolean;
}

function emailError(email: string): string | undefined {
  if (!email) return 'Enter your email address.';
  return /^[^\s@]+@[^\s@]+$/.test(email) ? undefined : 'Enter an email address like name@example.com.';
}

function withoutEmpty(errors: FieldErrors): FieldErrors {
  return Object.fromEntries(Object.entries(errors).filter(([, message]) => message));
}

export function validateLogin(email: string, password: string): FieldErrors {
  return withoutEmpty({
    email: emailError(email),
    password: password ? undefined : 'Enter your password.',
  });
}

export function validateRegister({ fullName, email, password, acceptTerms }: RegisterValues): FieldErrors {
  const passwordOk =
    password.length >= 8 &&
    new TextEncoder().encode(password).length <= 72 &&
    /\p{L}/u.test(password) &&
    /\p{Nd}/u.test(password);

  return withoutEmpty({
    fullName: fullName ? undefined : 'Enter your full name.',
    email: emailError(email),
    password: !passwordOk
      ? 'Use 8 to 72 characters with at least one letter and one number.'
      : password.trim().toLowerCase() === email.toLowerCase()
        ? 'Your password can’t be your email address.'
        : undefined,
    acceptTerms: acceptTerms ? undefined : 'Accept the terms to create an account.',
  });
}
