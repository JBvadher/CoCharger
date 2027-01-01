import { formatDay, formatTime, asDate } from '../../lib/localTime';
import type { AvailabilityDay } from '../search/api';
import { DAY_MINUTES, freePeriods, freeRanges } from '../search/availability';
import styles from './TimePicker.module.css';

const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
const monthName = new Intl.DateTimeFormat('en-IN', { month: 'short', timeZone: 'UTC' });

interface CalendarProps {
  days: AvailabilityDay[];
  selected: string | undefined;
  onSelect: (date: string) => void;
}

/** A month of days from today. The bar on a day shows its free hours, from midnight to midnight. */
export function AvailabilityCalendar({ days, selected, onSelect }: CalendarProps) {
  const firstColumn = (asDate(days[0]!.date).getUTCDay() + 6) % 7;
  return (
    <fieldset className={styles.group}>
      <legend>Day</legend>
      <div className={styles.weekdays} aria-hidden="true">
        {WEEKDAYS.map((name) => (
          <span key={name}>{name}</span>
        ))}
      </div>
      <div className={styles.days}>
        {days.map((day, index) => {
          const date = asDate(day.date);
          const free = day.slots.length > 0;
          return (
            <label key={day.date} className={styles.day} style={index === 0 ? { gridColumnStart: firstColumn + 1 } : undefined}>
              <input
                type="radio"
                name="day"
                aria-label={`${formatDay(day.date)}, ${free ? `free ${freePeriods(day).join(', ')}` : 'not free'}`}
                checked={day.date === selected}
                disabled={!free}
                onChange={() => onSelect(day.date)}
              />
              <span className={styles.number} aria-hidden="true">
                {date.getUTCDate()}
                {(index === 0 || date.getUTCDate() === 1) && <small> {monthName.format(date)}</small>}
              </span>
              <span className={styles.bar} aria-hidden="true">
                {freeRanges(day).map(({ start, end }) => (
                  <span
                    key={start}
                    style={{ left: `${(start / DAY_MINUTES) * 100}%`, width: `${((end - start) / DAY_MINUTES) * 100}%` }}
                  />
                ))}
              </span>
            </label>
          );
        })}
      </div>
      <p className={styles.legend}>Green marks the free hours of each day, from midnight to midnight.</p>
    </fieldset>
  );
}

interface SlotsProps {
  day: AvailabilityDay;
  selected: string | undefined;
  onSelect: (startAt: string) => void;
}

/** The free start times of one day; taken times are not offered. */
export function SlotPicker({ day, selected, onSelect }: SlotsProps) {
  return (
    <fieldset className={styles.group}>
      <legend>Start time on {formatDay(day.date)}</legend>
      <div className={styles.slots}>
        {day.slots.map(({ startAt, localStart }) => (
          <label key={startAt}>
            <input type="radio" name="start" checked={startAt === selected} onChange={() => onSelect(startAt)} />
            <span>{formatTime(asDate(localStart))}</span>
          </label>
        ))}
      </div>
    </fieldset>
  );
}
