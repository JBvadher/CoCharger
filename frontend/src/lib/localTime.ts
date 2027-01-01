// Local times such as "2027-01-01T18:00:00" belong to the charger's time zone, not the browser's. They are
// read and printed as if they were UTC, so they never shift.
export const asDate = (local: string) => new Date(`${local.length === 10 ? `${local}T00:00:00` : local}Z`);

const timeFormat = new Intl.DateTimeFormat('en-IN', { hour: 'numeric', minute: '2-digit', timeZone: 'UTC' });
const dayFormat = new Intl.DateTimeFormat('en-IN', {
  weekday: 'short',
  day: 'numeric',
  month: 'short',
  timeZone: 'UTC',
});

export const formatTime = (date: Date) => timeFormat.format(date).replace(':00', '');

export const formatDay = (date: string) => dayFormat.format(asDate(date));

/** Today's date, as yyyy-MM-dd, in a time zone. */
export const todayIn = (timeZone: string, now = new Date()) =>
  new Intl.DateTimeFormat('en-CA', { year: 'numeric', month: '2-digit', day: '2-digit', timeZone }).format(now);

const timeOf = (local: string) => formatTime(asDate(local));

/** "Sat, 2 Jan, 6 pm to 8 pm"; the second day is named only when it is another one. */
export function formatPeriod(localStart: string, localEnd: string): string {
  const [startDay, endDay] = [localStart.slice(0, 10), localEnd.slice(0, 10)];
  return `${formatDay(startDay)}, ${timeOf(localStart)} to ${startDay === endDay ? '' : `${formatDay(endDay)}, `}${timeOf(localEnd)}`;
}

/** A moment, as date and time in a time zone. */
export const formatMoment = (instant: string, timeZone: string) =>
  new Intl.DateTimeFormat('en-IN', { dateStyle: 'medium', timeStyle: 'short', timeZone }).format(new Date(instant));
