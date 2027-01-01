import type { FieldErrors } from '../../components/Form';
import { text } from '../../components/Form';
import { dayName } from './labels';
import type { OpenHours } from './api';

// The same rules as the backend, which checks everything again.

export const MAX_FILE_BYTES = 5 * 1024 * 1024;

const required = (data: FormData, name: string, message: string) => (text(data, name) ? undefined : message);

function decimalError(value: string, decimals: number, min: number, max: number, message: string) {
  const valid = new RegExp(`^-?\\d+(\\.\\d{1,${decimals}})?$`).test(value);
  return valid && Number(value) >= min && Number(value) <= max ? undefined : message;
}

// ---------- Onboarding ----------

export const validateHostProfile = (data: FormData): FieldErrors => ({
  hostType: required(data, 'hostType', 'Choose who is hosting.'),
  displayName: required(data, 'displayName', 'Enter the name drivers will see.'),
});

export const validateBusinessDetails = (data: FormData, business: boolean): FieldErrors => {
  const gstin = text(data, 'gstin').toUpperCase();
  return {
    addressId: required(data, 'addressId', 'Choose an address.'),
    legalName: business ? required(data, 'legalName', 'Enter the registered business name.') : undefined,
    gstin:
      gstin && !/^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/.test(gstin)
        ? 'Enter the 15-character GSTIN, or leave this empty.'
        : undefined,
  };
};

export function validateDocument(data: FormData): FieldErrors {
  const file = data.get('file') as File;
  return {
    documentType: required(data, 'documentType', 'Choose the document.'),
    documentLast4: /^[A-Z0-9]{4}$/i.test(text(data, 'documentLast4').replace(/[\s-]/g, ''))
      ? undefined
      : 'Enter only the last 4 letters or digits.',
    file: !file?.size
      ? 'Choose a file.'
      : file.size > MAX_FILE_BYTES
        ? 'This file is larger than 5 MB. Choose a smaller one.'
        : undefined,
  };
}

export const validateBankAccount = (data: FormData): FieldErrors => ({
  accountHolderName: required(data, 'accountHolderName', 'Enter the account holder’s name.'),
  bankName: required(data, 'bankName', 'Enter the bank’s name.'),
  accountNumber: /^[0-9]{9,18}$/.test(text(data, 'accountNumber').replace(/[\s-]/g, ''))
    ? undefined
    : 'Enter an account number of 9 to 18 digits.',
  ifsc: /^[A-Z]{4}0[A-Z0-9]{6}$/i.test(text(data, 'ifsc')) ? undefined : 'Enter the 11-character IFSC, such as HDFC0001234.',
});

// ---------- Listing ----------

export const validateBasics = (data: FormData): FieldErrors => ({
  name: text(data, 'name').length >= 5 ? undefined : 'Enter a name of at least 5 characters.',
  propertyType: required(data, 'propertyType', 'Choose where the charger is.'),
  description: required(data, 'description', 'Describe the charger for drivers.'),
});

export const validateLocation = (data: FormData): FieldErrors => ({
  addressLine1: required(data, 'addressLine1', 'Enter the house or building and street.'),
  city: required(data, 'city', 'Enter the city.'),
  state: required(data, 'state', 'Enter the state.'),
  pinCode: /^[1-9][0-9]{5}$/.test(text(data, 'pinCode')) ? undefined : 'Enter the 6-digit PIN code.',
  latitude: decimalError(text(data, 'latitude'), 6, -90, 90, 'Mark the charger on the map, or enter its latitude.'),
  longitude: decimalError(text(data, 'longitude'), 6, -180, 180, 'Mark the charger on the map, or enter its longitude.'),
});

export const POWER_RANGE = { AC: [0.1, 43], DC: [5, 350] } as const;

export function validateSpecifications(data: FormData): FieldErrors {
  const type = text(data, 'chargerType') as 'AC' | 'DC' | '';
  const connectors = data.getAll('connectorTypes').length;
  const [min, max] = POWER_RANGE[type || 'DC'];
  const count = text(data, 'numberOfConnectors');
  return {
    chargerType: type ? undefined : 'Choose AC or DC.',
    connectorTypes: type && connectors === 0 ? 'Choose at least one connector.' : undefined,
    powerKw: type
      ? decimalError(text(data, 'powerKw'), 1, min, max, `Enter ${min} to ${max} kW for ${type}, with at most one decimal.`)
      : required(data, 'powerKw', 'Enter the power in kW.'),
    numberOfConnectors: !/^([1-9]|1[0-9]|20)$/.test(count)
      ? 'Enter a number from 1 to 20.'
      : Number(count) < connectors
        ? 'There must be at least one connector for each type you chose.'
        : undefined,
  };
}

export const validateAmenities = (data: FormData): FieldErrors => ({
  parkingType: required(data, 'parkingType', 'Choose where drivers park.'),
});

// Input names are the API's field names.
export const validatePrice = (data: FormData): FieldErrors => ({
  'pricing.hourlyRate': decimalError(
    text(data, 'pricing.hourlyRate'),
    2,
    1,
    100_000,
    'Enter an amount from ₹1 to ₹1,00,000, such as 80 or 80.50.',
  ),
  'pricing.minimumPrice': text(data, 'pricing.minimumPrice')
    ? decimalError(text(data, 'pricing.minimumPrice'), 2, 0, 100_000, 'Enter an amount up to ₹1,00,000, or leave this empty.')
    : undefined,
});

// ---------- Availability ----------

/** Times are HH:mm, so they sort as text. */
export function validateHours(hours: OpenHours[]): FieldErrors {
  const errors: FieldErrors = {};
  hours.forEach((window, index) => {
    if (window.end <= window.start) {
      errors[`customWindows[${index}].end`] =
        'This must be after the opening time. To stay open overnight, close at 24:00 and open the next day at 00:00.';
    } else if (
      hours.some(
        (other, i) =>
          i < index && other.dayOfWeek === window.dayOfWeek && other.start < window.end && window.start < other.end,
      )
    ) {
      errors[`customWindows[${index}].start`] = `These hours overlap with others on ${dayName(window.dayOfWeek)}.`;
    }
  });
  return errors;
}
