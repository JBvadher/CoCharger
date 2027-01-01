import { apiBlob, apiGet, apiSend, apiUpload } from '../../api/client';
import type { Address } from '../account/api';
import type { Option, Page } from '../search/api';

// The API leaves out fields without a value, so they are optional here.

// ---------- Onboarding ----------

export type HostStatus = 'DRAFT' | 'SUBMITTED' | 'UNDER_REVIEW' | 'VERIFIED' | 'REJECTED' | 'SUSPENDED';
export type HostType = 'INDIVIDUAL' | 'BUSINESS';

export type OnboardingStep =
  | 'HOST_PROFILE'
  | 'BUSINESS_DETAILS'
  | 'IDENTITY_DOCUMENT'
  | 'BUSINESS_DOCUMENT'
  | 'PAYOUT_DETAILS'
  | 'HOST_AGREEMENT'
  | 'SUBMISSION'
  | 'VERIFICATION';

export interface Onboarding {
  status: HostStatus;
  hostType: HostType;
  displayName: string;
  bio?: string;
  business: { legalName?: string; gstin?: string; address?: Address };
  payout?: { accountHolderName: string; bankName: string; accountNumberMasked: string; ifsc: string };
  agreement: { currentVersion: string; upToDate: boolean };
  verifications: {
    id: number;
    type: string;
    status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'EXPIRED';
    documentType?: string;
    last4?: string;
  }[];
  progress: { steps: { step: OnboardingStep; complete: boolean }[]; canSubmit: boolean };
  rejectionReason?: string;
  suspensionReason?: string;
}

export interface HostProfileInput {
  hostType: HostType;
  displayName: string;
  bio: string | null;
}

/** Adds the host role to this account. Calling it again changes nothing. */
export const becomeHost = (input: HostProfileInput) => apiSend<unknown>('POST', '/users/me/host-capability', input);

export const getOnboarding = () => apiGet<Onboarding>('/host/onboarding');

export const saveHostProfile = (input: HostProfileInput) => apiSend<Onboarding>('PUT', '/host/onboarding/profile', input);

export const saveBusinessDetails = (input: { addressId: number; legalName: string | null; gstin: string | null }) =>
  apiSend<Onboarding>('PUT', '/host/onboarding/business-details', input);

export const uploadDocument = (data: FormData) => apiUpload<Onboarding>('/host/onboarding/documents', data);

export const saveBankAccount = (input: {
  accountHolderName: string;
  bankName: string;
  accountNumber: string;
  ifsc: string;
}) => apiSend<Onboarding>('PUT', '/host/onboarding/payout', input);

export const acceptAgreement = (version: string) =>
  apiSend<Onboarding>('POST', '/host/onboarding/agreement', { version, accept: true });

export const submitOnboarding = () => apiSend<Onboarding>('POST', '/host/onboarding/submit');

// ---------- Listings ----------

export const LISTING_STATUSES = [
  'DRAFT',
  'SUBMITTED',
  'UNDER_REVIEW',
  'REJECTED',
  'APPROVED',
  'PUBLISHED',
  'PAUSED',
  'SUSPENDED',
  'ARCHIVED',
] as const;
export type ListingStatus = (typeof LISTING_STATUSES)[number];

export type ChargerType = 'AC' | 'DC';

export interface ListingSummary {
  id: number;
  name: string;
  status: ListingStatus;
  city?: string;
  locality?: string;
  chargerType?: ChargerType;
  powerKw?: number;
  currency?: string;
  hourlyRate?: number;
  coverPhotoId?: number;
  updatedAt: string;
}

export interface ListingAddress {
  addressLine1: string;
  addressLine2?: string;
  landmark?: string;
  locality?: string;
  city: string;
  state: string;
  pinCode: string;
  country: string;
  latitude: number;
  longitude: number;
}

/** What a listing still needs before it can be submitted. */
export type MissingField =
  | 'description'
  | 'propertyType'
  | 'address'
  | 'chargerType'
  | 'connectorTypes'
  | 'powerKw'
  | 'parkingType'
  | 'pricing'
  | 'photos'
  | 'availability';

interface ListingDetails {
  name: string;
  description?: string;
  propertyType?: string;
  chargerType?: ChargerType;
  connectorTypes: string[];
  powerKw?: number;
  manufacturer?: string;
  model?: string;
  numberOfConnectors: number;
  tetheredCable: boolean;
  parkingType?: string;
  parkingDetails?: string;
  accessInstructions?: string;
  houseRules?: string;
}

export interface Listing extends ListingDetails {
  id: number;
  status: ListingStatus;
  address?: ListingAddress;
  amenities: Option[];
  pricing?: { currency: string; hourlyRate: number; minimumPrice?: number };
  photos: { id: number; cover: boolean }[];
  missingFields: MissingField[];
  canSubmit: boolean;
  rejectionReason?: string;
  suspensionReason?: string;
}

/** Amounts are sent as typed (decimal text), never as floating-point results. */
export type ListingInput = Partial<Omit<ListingDetails, 'powerKw'> & Omit<ListingAddress, 'latitude' | 'longitude'>> & {
  latitude?: string | number;
  longitude?: string | number;
  powerKw?: string | number;
  amenities?: string[];
  pricing?: { hourlyRate: string | number; minimumPrice?: string | number };
};

const listingPath = (id: number, rest = '') => `/host/chargers/${id}${rest}`;

export const getListings = (query: string) => apiGet<Page<ListingSummary>>(`/host/chargers${query}`);

/** Every listing except archived ones; a host can have 20 by default. */
export const getAllListings = () => getListings('?size=100');

export const getListing = (id: number) => apiGet<Listing>(listingPath(id));

export const createListing = (input: ListingInput) => apiSend<Listing>('POST', '/host/chargers', input);

function toInput(listing: Listing): ListingInput {
  const { name, description, propertyType, chargerType, connectorTypes, powerKw, manufacturer, model } = listing;
  const { numberOfConnectors, tetheredCable, parkingType, parkingDetails, accessInstructions, houseRules } = listing;
  return {
    name,
    description,
    propertyType,
    ...listing.address,
    chargerType,
    connectorTypes,
    powerKw,
    manufacturer,
    model,
    numberOfConnectors,
    tetheredCable,
    parkingType,
    parkingDetails,
    accessInstructions,
    houseRules,
    amenities: listing.amenities.map(({ code }) => code),
    pricing: listing.pricing && { hourlyRate: listing.pricing.hourlyRate, minimumPrice: listing.pricing.minimumPrice },
  };
}

/** Saving replaces the whole listing, so the part that changed is laid over what the server has now. */
export async function saveListing(id: number, changes: ListingInput): Promise<Listing> {
  return apiSend<Listing>('PUT', listingPath(id), { ...toInput(await getListing(id)), ...changes });
}

/** `resume` also publishes an approved listing for the first time. */
export const changeListing = (id: number, action: 'submit' | 'resume' | 'pause' | 'archive') =>
  apiSend<Listing>('POST', listingPath(id, `/${action}`));

export function addPhoto(id: number, photo: Blob): Promise<Listing> {
  const data = new FormData();
  data.set('file', photo, 'photo');
  return apiUpload<Listing>(listingPath(id, '/photos'), data);
}

export const setCoverPhoto = (id: number, photoId: number) =>
  apiSend<Listing>('POST', listingPath(id, `/photos/${photoId}/cover`));

export const deletePhoto = (id: number, photoId: number) =>
  apiSend<Listing>('DELETE', listingPath(id, `/photos/${photoId}`));

export const getPhoto = (id: number, photoId: number) => apiBlob(listingPath(id, `/photos/${photoId}`));

// ---------- Availability ----------

export const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'] as const;
export type Day = (typeof DAYS)[number];

export interface OpenHours {
  dayOfWeek: Day;
  start: string;
  end: string;
}

interface BookingLimits {
  minDurationMinutes: number;
  maxDurationMinutes: number;
  advanceBookingDays: number;
  minNoticeMinutes: number;
}

/** A rule without a value follows the platform. */
export interface BookingRulesInput {
  minBookingMinutes?: number;
  maxBookingMinutes?: number;
  advanceBookingDays?: number;
  minNoticeMinutes?: number;
}

export interface Block {
  id: number;
  type: 'BLOCKED' | 'HOLIDAY';
  localStart: string;
  localEnd: string;
  /** Only for whole days; the end date is included. */
  startDate?: string;
  endDate?: string;
  reason?: string;
}

export interface Availability {
  timeZone: string;
  configured: boolean;
  weeklyWindows: OpenHours[];
  bookingRules: BookingRulesInput;
  platformLimits: BookingLimits;
  closure?: { localFrom: string; localUntil?: string; reason?: string };
  blocks: Block[];
  bookingsOutsideSchedule: number;
}

export const getAvailability = (id: number) => apiGet<Availability>(listingPath(id, '/availability'));

export const saveAvailability = (id: number, customWindows: OpenHours[], rules: BookingRulesInput) =>
  apiSend<Availability>('PUT', listingPath(id, '/availability'), { customWindows, ...rules });

export interface BlockInput {
  type: Block['type'];
  startDate?: string;
  endDate?: string;
  startAt?: string;
  endAt?: string;
  reason?: string;
}

export const addBlock = (id: number, input: BlockInput) =>
  apiSend<Block>('POST', listingPath(id, '/availability/blocks'), input);

export const removeBlock = (id: number, blockId: number) =>
  apiSend<void>('DELETE', listingPath(id, `/availability/blocks/${blockId}`));

export const closeCharger = (id: number, until?: string, reason?: string) =>
  apiSend<Availability>('PUT', listingPath(id, '/availability/closure'), { until, reason });

export const reopenCharger = (id: number) => apiSend<Availability>('DELETE', listingPath(id, '/availability/closure'));
