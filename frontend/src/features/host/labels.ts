import type { HostStatus, ListingStatus, MissingField } from './api';

export type Tone = 'live' | 'waiting' | 'attention' | 'plain';

export const LISTING_STATUS: Record<ListingStatus, { label: string; tone: Tone; text: string }> = {
  DRAFT: { label: 'Draft', tone: 'plain', text: 'Only you can see this listing. Finish it and submit it for approval.' },
  SUBMITTED: {
    label: 'Waiting for review',
    tone: 'waiting',
    text: 'EVShare has your listing and will review it. You can’t change it until there is a decision.',
  },
  UNDER_REVIEW: {
    label: 'In review',
    tone: 'waiting',
    text: 'EVShare is checking your listing. You can’t change it until there is a decision.',
  },
  REJECTED: {
    label: 'Changes needed',
    tone: 'attention',
    text: 'Your listing was not approved. Make the changes below and submit it again.',
  },
  APPROVED: {
    label: 'Approved, not live yet',
    tone: 'attention',
    text: 'Your listing is approved. Go live when you are ready for bookings.',
  },
  PUBLISHED: { label: 'Live', tone: 'live', text: 'Drivers can find and book this charger.' },
  PAUSED: { label: 'Paused', tone: 'plain', text: 'Drivers can’t find this charger. Bookings you already have stay.' },
  SUSPENDED: {
    label: 'Suspended',
    tone: 'attention',
    text: 'EVShare has taken this listing offline. You can’t change it until EVShare reinstates it.',
  },
  ARCHIVED: { label: 'Archived', tone: 'plain', text: 'This listing is closed for good and can’t be changed.' },
};

export const HOST_STATUS: Record<HostStatus, { label: string; tone: Tone; text: string }> = {
  DRAFT: {
    label: 'Not submitted',
    tone: 'plain',
    text: 'Complete the steps and submit them. You can list a charger once EVShare has verified you.',
  },
  SUBMITTED: {
    label: 'Waiting for review',
    tone: 'waiting',
    text: 'EVShare has your details and will check them. You can’t change them until there is a decision.',
  },
  UNDER_REVIEW: {
    label: 'In review',
    tone: 'waiting',
    text: 'EVShare is checking your details. You can’t change them until there is a decision.',
  },
  VERIFIED: { label: 'Verified', tone: 'live', text: 'You are a verified host and can list chargers.' },
  REJECTED: {
    label: 'Changes needed',
    tone: 'attention',
    text: 'Your details were not accepted. Make the changes below, upload your documents again and resubmit.',
  },
  SUSPENDED: {
    label: 'Suspended',
    tone: 'attention',
    text: 'EVShare has suspended hosting on this account. You can still book chargers as a driver.',
  },
};

/** The steps of the listing form, in order, with the details each one has to provide. */
export const LISTING_STEPS: { id: string; label: string; needs: MissingField[] }[] = [
  { id: 'basics', label: 'Basics', needs: ['description', 'propertyType'] },
  { id: 'location', label: 'Location', needs: ['address'] },
  { id: 'specifications', label: 'Charger', needs: ['chargerType', 'connectorTypes', 'powerKw'] },
  { id: 'amenities', label: 'Parking and amenities', needs: ['parkingType'] },
  { id: 'price', label: 'Price', needs: ['pricing'] },
  { id: 'photos', label: 'Photos', needs: ['photos'] },
  { id: 'availability', label: 'Availability', needs: ['availability'] },
];

export const PROPERTY_TYPES: Record<string, string> = {
  HOUSE: 'House',
  APARTMENT: 'Apartment building',
  OFFICE: 'Office',
  SHOP: 'Shop',
  RESTAURANT: 'Restaurant or café',
  HOTEL: 'Hotel',
  PARKING_FACILITY: 'Parking facility',
  OTHER: 'Something else',
};

export const PARKING_TYPES: Record<string, string> = {
  DRIVEWAY: 'Driveway',
  GARAGE: 'Garage',
  STREET: 'Street',
  CAR_PARK: 'Car park',
};

export const IDENTITY_DOCUMENTS: Record<string, string> = {
  AADHAAR: 'Aadhaar (masked)',
  PAN: 'PAN card',
  PASSPORT: 'Passport',
  DRIVING_LICENCE: 'Driving licence',
  VOTER_ID: 'Voter ID',
};

export const BUSINESS_DOCUMENTS: Record<string, string> = {
  GST_CERTIFICATE: 'GST certificate',
  CERTIFICATE_OF_INCORPORATION: 'Certificate of incorporation',
  UDYAM_CERTIFICATE: 'Udyam certificate',
  SHOP_ESTABLISHMENT_LICENCE: 'Shop and establishment licence',
  PARTNERSHIP_DEED: 'Partnership deed',
};

export const dayName = (day: string) => day.charAt(0) + day.slice(1).toLowerCase();

/** A date or local date-time from the API, such as 2027-01-05T10:00, shown as it is in the charger's time zone. */
export function formatLocal(value: string): string {
  const hasTime = value.includes('T');
  return new Intl.DateTimeFormat('en-IN', {
    dateStyle: 'medium',
    timeStyle: hasTime ? 'short' : undefined,
    timeZone: 'UTC',
  }).format(new Date(`${hasTime ? value.slice(0, 16) : `${value}T00:00`}Z`));
}
