import type { AvailabilityDay, ChargerSummary } from './api';

// Local times such as "2027-01-01T18:00:00" belong to the charger's time zone, not the browser's. They are
// read and printed as if they were UTC, so they never shift.
const asDate = (local: string) => new Date(`${local.length === 10 ? `${local}T00:00:00` : local}Z`);

const timeFormat = new Intl.DateTimeFormat('en-IN', { hour: 'numeric', minute: '2-digit', timeZone: 'UTC' });
const dayFormat = new Intl.DateTimeFormat('en-IN', {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
  timeZone: 'UTC',
});

const formatTime = (date: Date) => timeFormat.format(date).replace(':00', '');

export const formatDay = (date: string) => dayFormat.format(asDate(date));

/** Today's date, as yyyy-MM-dd, in a time zone. */
export const todayIn = (timeZone: string, now = new Date()) =>
  new Intl.DateTimeFormat('en-CA', { year: 'numeric', month: '2-digit', day: '2-digit', timeZone }).format(now);

/** When the charger can be booked: on the searched date, otherwise its next free start. */
export function availabilityLabel(
  next: ChargerSummary['nextAvailable'],
  searched: { date: string | null; time: string | null },
): string {
  if (searched.date) {
    const at = searched.time ? ` at ${formatTime(asDate(`${searched.date}T${searched.time}:00`))}` : '';
    return `Free on ${formatDay(searched.date)}${at}`;
  }
  if (!next) return 'No free times in the next 7 days';
  const date = next.localStart.slice(0, 10);
  const day = date === todayIn(next.timeZone) ? 'today' : formatDay(date);
  return `Free ${day} from ${formatTime(asDate(next.localStart))}`;
}

const MINUTE = 60_000;

/** Joins a day's half-hourly start times into periods such as "6 pm to midnight". */
export function freePeriods({ date, slots }: AvailabilityDay): string[] {
  const midnight = asDate(date).getTime() + 24 * 60 * MINUTE;
  const periods: { start: number; lastStart: number; end: number }[] = [];
  for (const slot of slots) {
    const start = asDate(slot.localStart).getTime();
    const end = Math.min(start + slot.maxDurationMinutes * MINUTE, midnight);
    const last = periods.at(-1);
    if (last && start - last.lastStart === 30 * MINUTE) {
      last.lastStart = start;
      last.end = Math.max(last.end, end);
    } else {
      periods.push({ start, lastStart: start, end });
    }
  }
  return periods.map(
    ({ start, end }) => `${formatTime(new Date(start))} to ${end === midnight ? 'midnight' : formatTime(new Date(end))}`,
  );
}
