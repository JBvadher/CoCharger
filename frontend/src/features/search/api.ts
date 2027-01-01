import { API_BASE_URL, send } from '../../api/http';
import { placeQueries, toApiQuery } from './searchParams';

export interface Page<T> {
  items: T[];
  page: number;
  totalItems: number;
  totalPages: number;
}

/** What GET /chargers returns. There is no exact address or position in it, by design. */
export interface ChargerSummary {
  id: number;
  name: string;
  area?: string;
  city: string;
  approximateLocation: { latitude: number; longitude: number; radiusMeters: number };
  distanceKm?: number;
  chargerType: 'AC' | 'DC';
  connectorTypes: string[];
  powerKw: number;
  pricing: { currency: string; hourlyRate: number; minimumPrice?: number };
  averageRating?: number;
  reviewCount: number;
  coverPhotoId?: number;
  nextAvailable?: { startAt: string; localStart: string; timeZone: string };
}

export interface ChargerDetail extends Omit<ChargerSummary, 'distanceKm' | 'coverPhotoId' | 'nextAvailable'> {
  description?: string;
  manufacturer?: string;
  model?: string;
  numberOfConnectors: number;
  tetheredCable: boolean;
  parkingType: 'DRIVEWAY' | 'GARAGE' | 'STREET' | 'CAR_PARK';
  parkingDetails?: string;
  houseRules?: string;
  amenities: Option[];
  host: { displayName: string; memberSince: string };
  bookingRules: { minDurationMinutes: number; maxDurationMinutes: number };
  photoIds: number[];
}

/** A free start time. It can be booked for any length up to the maximum, in 30-minute steps. */
export interface Slot {
  startAt: string;
  localStart: string;
  maxDurationMinutes: number;
}

export interface AvailabilityDay {
  date: string;
  slots: Slot[];
}

export interface Availability {
  timeZone: string;
  rules: { minDurationMinutes: number; advanceBookingDays: number };
  days: AvailabilityDay[];
}

/** An entry of a reference list. */
export interface Option {
  code: string;
  name: string;
}

export interface ConnectorType extends Option {
  currentType: 'AC' | 'DC' | 'AC_DC';
}

// Discovery is public, so these calls go without the session.

/**
 * Searches with the page's URL parameters. The API has separate city, area and PIN code filters, so
 * a typed place is tried as each until one matches.
 */
export async function searchChargers(params: URLSearchParams): Promise<Page<ChargerSummary>> {
  let result: Page<ChargerSummary> | undefined;
  for (const place of placeQueries(params)) {
    result = await send<Page<ChargerSummary>>(`/chargers?${toApiQuery(params, place)}`);
    if (result.totalItems > 0) break;
  }
  return result!;
}

export const getCharger = (id: string) => send<ChargerDetail>(`/chargers/${id}`);

/** Real free times as of now: open hours without bookings, unpaid holds and blocked times. At most 31 days. */
export const getAvailability = (id: number, days: number, from?: string) =>
  send<Availability>(`/chargers/${id}/availability?days=${days}${from ? `&from=${from}` : ''}`);

export const listConnectorTypes = () => send<ConnectorType[]>('/public/connector-types');

export const listAmenities = () => send<Option[]>('/public/amenities');

export const photoUrl = (chargerId: number, photoId: number) =>
  `${API_BASE_URL}/chargers/${chargerId}/photos/${photoId}`;
