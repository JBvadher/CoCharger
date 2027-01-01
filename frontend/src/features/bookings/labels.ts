import { ApiError } from '../../api/errors';
import type { Tone } from '../../components/StatusBadge';
import type { BookingStatus } from './api';

export const BOOKING_STATUS: Record<BookingStatus, { label: string; tone: Tone }> = {
  PENDING_PAYMENT: { label: 'Waiting for payment', tone: 'attention' },
  CONFIRMED: { label: 'Confirmed', tone: 'live' },
  IN_PROGRESS: { label: 'In progress', tone: 'live' },
  COMPLETED: { label: 'Completed', tone: 'plain' },
  CANCELLED: { label: 'Cancelled', tone: 'plain' },
  EXPIRED: { label: 'Expired, not paid', tone: 'plain' },
  REFUND_PENDING: { label: 'Refund on its way', tone: 'waiting' },
  REFUNDED: { label: 'Refunded', tone: 'plain' },
  DISPUTED: { label: 'Being reviewed', tone: 'attention' },
};

/** Bookings that still lead to a charging session. Cancelled and expired ones also lie in the future. */
export const ACTIVE_STATUSES: BookingStatus[] = ['PENDING_PAYMENT', 'CONFIRMED', 'IN_PROGRESS', 'DISPUTED'];

const TIME_PROBLEMS = new Set([
  'SLOT_UNAVAILABLE',
  'SLOT_BLOCKED',
  'OUTSIDE_AVAILABILITY',
  'TEMPORARILY_CLOSED',
  'LEAD_TIME_TOO_SHORT',
  'BEYOND_BOOKING_HORIZON',
  'INVALID_DURATION',
  'INVALID_TIME_STEP',
]);

/** The backend refused the chosen time itself, so the driver has to choose another one. */
export const isTimeProblem = (error: unknown): error is ApiError =>
  error instanceof ApiError && TIME_PROBLEMS.has(error.code);

/** Where a refused booking can be put right. */
export const FIX_LINKS: Record<string, { to: string; label: string }> = {
  PHONE_REQUIRED: { to: '/account/profile', label: 'Add your mobile number' },
  TOO_MANY_PENDING: { to: '/bookings', label: 'See your bookings' },
  TOO_MANY_OVERLAPPING: { to: '/bookings', label: 'See your bookings' },
  VEHICLE_NOT_FOUND: { to: '/vehicles', label: 'See your vehicles' },
  CHARGER_NOT_AVAILABLE: { to: '/chargers', label: 'Find another charger' },
};
