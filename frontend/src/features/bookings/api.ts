import { apiGet, apiRequest, apiSend } from '../../api/client';
import type { Page } from '../search/api';

export type BookingStatus =
  | 'PENDING_PAYMENT'
  | 'CONFIRMED'
  | 'CANCELLED'
  | 'IN_PROGRESS'
  | 'COMPLETED'
  | 'EXPIRED'
  | 'REFUND_PENDING'
  | 'REFUNDED'
  | 'DISPUTED';

/** There is no price in it: only the backend calculates prices. */
export interface BookingRequest {
  chargerId: number;
  vehicleId: number;
  startAt: string;
  durationMinutes: number;
}

export interface PriceItem {
  type: 'TIME_CHARGE' | 'MINIMUM_PRICE_ADJUSTMENT';
  description: string;
  /** Hours for TIME_CHARGE. */
  quantity: number;
  unitAmount: number;
  amount: number;
}

export interface CancellationPolicy {
  fullRefundMinHours: number;
  partialRefundMinHours: number;
  partialRefundPercent: number;
}

export interface Quote {
  connectorType: string;
  localStart: string;
  localEnd: string;
  currency: string;
  totalAmount: number;
  priceItems: PriceItem[];
  cancellationPolicy: CancellationPolicy;
}

export interface Booking {
  reference: string;
  status: BookingStatus;
  chargerId: number;
  chargerName: string;
  area?: string;
  city?: string;
  startAt: string;
  localStart: string;
  localEnd: string;
  timeZone: string;
  vehicle: string;
  currency: string;
  totalAmount: number;
}

export type Actor = 'DRIVER' | 'HOST' | 'ADMIN' | 'SYSTEM';

export interface BookingDetail {
  booking: Booking;
  hostName: string;
  connectorType: string;
  vehicleRegistration?: string;
  priceItems: PriceItem[];
  cancellationPolicy: CancellationPolicy;
  /** Only while the booking can still be paid. */
  payBefore?: string;
  cancellation?: { at: string; by: Actor; reason?: string };
  refunds: { amount: number; currency: string; percent: number; status: 'PENDING' | 'PROCESSING' | 'SUCCEEDED' | 'FAILED' }[];
  /** Only around a confirmed booking, like the host's phone number. */
  site?: {
    addressLine1: string;
    addressLine2?: string;
    landmark?: string;
    area?: string;
    city: string;
    state?: string;
    pinCode: string;
    latitude?: number;
    longitude?: number;
    accessInstructions?: string;
  };
  hostPhone?: string;
  statusHistory: { to: BookingStatus; by: Actor; reason?: string; at: string }[];
}

export interface PaymentSession {
  provider: string;
  orderId: string;
  amount: number;
  currency: string;
  /** Public values of the provider. FAKE, the simulated provider of development, hands out a ready result. */
  checkout: Record<string, string>;
}

export interface CancellationPreview {
  currency: string;
  paidAmount: number;
  refundPercent: number;
  refundAmount: number;
}

/** For one attempt: sending the same key again never books or charges twice. Also works without HTTPS. */
export const newIdempotencyKey = () =>
  Array.from(crypto.getRandomValues(new Uint8Array(16)), (byte) => byte.toString(16).padStart(2, '0')).join('');

const postOnce = <T>(path: string, key: string, body?: unknown) =>
  apiRequest<T>(path, {
    method: 'POST',
    headers: { 'Idempotency-Key': key },
    body: body === undefined ? undefined : JSON.stringify(body),
  });

export const getQuote = (request: BookingRequest) => apiSend<Quote>('POST', '/bookings/quote', request);

export const createBooking = (request: BookingRequest, key: string) =>
  postOnce<BookingDetail>('/bookings', key, request);

export const getBookings = (query: string) => apiGet<Page<Booking>>(`/bookings?${query}`);

export const getBooking = (reference: string) => apiGet<BookingDetail>(`/bookings/${encodeURIComponent(reference)}`);

export const startPayment = (reference: string, key: string) =>
  postOnce<PaymentSession>(`/bookings/${reference}/payment`, key);

export const verifyPayment = (reference: string, result: { orderId: string; paymentId: string; signature: string }) =>
  apiSend<BookingDetail>('POST', `/bookings/${reference}/payment/verify`, result);

export const previewCancellation = (reference: string) =>
  apiGet<CancellationPreview>(`/bookings/${reference}/cancellation-preview`);

export const cancelBooking = (reference: string, reason?: string) =>
  apiSend<BookingDetail>('POST', `/bookings/${reference}/cancel`, { reason });
