import type { FieldErrors } from '../../components/Form';
import type { AddressInput } from './api';

/** Same rule as the backend: separators are ignored, a leading 00 means +, a country code is required. */
export function phoneError(phone: string): string | undefined {
  if (!phone) return 'Enter your mobile number.';
  const digits = phone.replace(/[\s.()-]/g, '').replace(/^00/, '+');
  return /^\+[1-9][0-9]{6,14}$/.test(digits)
    ? undefined
    : 'Enter the number with its country code, for example +91 98765 43210.';
}

export function validateAddress(address: AddressInput): FieldErrors {
  const postalOk =
    address.countryCode === 'IN'
      ? /^[1-9][0-9]{5}$/.test(address.postalCode)
      : /^[A-Za-z0-9][A-Za-z0-9 -]{1,18}[A-Za-z0-9]$/.test(address.postalCode);

  return {
    line1: address.line1 ? undefined : 'Enter the house or building and street.',
    city: address.city ? undefined : 'Enter the city.',
    postalCode: postalOk
      ? undefined
      : address.countryCode === 'IN'
        ? 'Enter the 6-digit PIN code.'
        : 'Enter a valid postal code.',
  };
}
