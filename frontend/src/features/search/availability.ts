import { asDate, formatDay, formatTime, todayIn } from '../../lib/localTime';
import type { AvailabilityDay, ChargerSummary } from './api';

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
export const DAY_MINUTES = 24 * 60;

/** Joins a day's half-hourly start times into free periods, in minutes from the day's midnight. */
export function freeRanges({ date, slots }: AvailabilityDay): { start: number; end: number }[] {
  const midnight = asDate(date).getTime();
  const ranges: { start: number; lastStart: number; end: number }[] = [];
  for (const slot of slots) {
    const start = (asDate(slot.localStart).getTime() - midnight) / MINUTE;
    const end = Math.min(start + slot.maxDurationMinutes, DAY_MINUTES);
    const last = ranges.at(-1);
    if (last && start - last.lastStart === 30) {
      last.lastStart = start;
      last.end = Math.max(last.end, end);
    } else {
      ranges.push({ start, lastStart: start, end });
    }
  }
  return ranges;
}

/** The free periods as text, such as "6 pm to midnight". */
export function freePeriods(day: AvailabilityDay): string[] {
  const time = (minutes: number) =>
    minutes === DAY_MINUTES ? 'midnight' : formatTime(new Date(asDate(day.date).getTime() + minutes * MINUTE));
  return freeRanges(day).map(({ start, end }) => `${time(start)} to ${time(end)}`);
}
