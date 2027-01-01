import { useCallback, useEffect, useRef, useState } from 'react';
import { useSearchParams } from 'react-router';
import type { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import Field from '../../components/Field';
import LoadError from '../../components/LoadError';
import { asDate, formatTime, todayIn } from '../../lib/localTime';
import { getAvailability, type ChargerDetail, type Slot } from '../search/api';
import { formatDuration } from '../search/labels';
import styles from './BookingSection.module.css';
import BookingSummary from './BookingSummary';
import { AvailabilityCalendar, SlotPicker } from './TimePicker';

const WINDOW_DAYS = 31; // the most the API returns at once, and enough for the default 30 days ahead
const DEFAULT_MINUTES = 60;

const addDays = (date: string, days: number) =>
  new Date(asDate(date).getTime() + days * 24 * 60 * 60_000).toISOString().slice(0, 10);

const endOf = (slot: Slot, minutes: number) => new Date(asDate(slot.localStart).getTime() + minutes * 60_000);

interface Props {
  charger: ChargerDetail;
  connectorName: (code: string) => string;
}

/**
 * Day, start, length and price of a booking. The choice lives in the page address, so it survives
 * logging in, adding a vehicle and the Back button. It is only a wish: the free times come from the
 * backend, which checks the choice again for the price and once more, under a lock, when reserving.
 */
export default function BookingSection({ charger, connectorName }: Props) {
  const [params, setParams] = useSearchParams();
  const [from, setFrom] = useState<string>();
  const load = useCallback(
    async () => ({ from, ...(await getAvailability(charger.id, WINDOW_DAYS, from)) }),
    [charger.id, from],
  );
  const { data: loaded, setData, error, reload } = useApiData(load);
  const data = loaded?.from === from ? loaded : null;
  const [refused, setRefused] = useState('');
  const refusedRef = useRef<HTMLParagraphElement>(null);

  useEffect(() => {
    if (refused) refusedRef.current!.focus();
  }, [refused]);

  function choose(changes: Record<'date' | 'start' | 'minutes', string | null>) {
    setRefused('');
    const next = new URLSearchParams(params);
    for (const [name, value] of Object.entries(changes)) {
      if (value) next.set(name, value);
      else next.delete(name);
    }
    setParams(next, { replace: true });
  }

  /** The backend refused the time: drop it and show what is free now. */
  function handleRefused(reason: ApiError) {
    choose({ date: params.get('date'), start: null, minutes: null });
    setRefused(
      reason.code === 'SLOT_UNAVAILABLE'
        ? 'This time has just been taken, so it was not booked and you were not charged. The times below are up to date: choose another one.'
        : `${errorMessage(reason)} Nothing was booked or charged. The times below are up to date: choose another one.`,
    );
    setData(null);
    reload();
  }

  const date = params.get('date');
  const start = params.get('start');
  const minutes = params.get('minutes');
  const day = data?.days.find((one) => one.date === date) ?? data?.days.find(({ slots }) => slots.length > 0);
  const slot = day?.slots.find(({ startAt }) => startAt === start);
  const lengths: number[] = [];
  if (data && slot) {
    for (let m = data.rules.minDurationMinutes; m <= slot.maxDurationMinutes; m += 30) lengths.push(m);
  }
  const wanted = Number(minutes) || DEFAULT_MINUTES;
  // The longest free length that is not longer than wanted, otherwise the shortest one.
  const length = lengths.filter((m) => m <= wanted).at(-1) ?? lengths[0];

  const lastDate = data && addDays(todayIn(data.timeZone), data.rules.advanceBookingDays);
  const nextFrom = data && addDays(data.days[0]!.date, WINDOW_DAYS);

  return (
    <section className={styles.section} aria-labelledby="book">
      <h2 id="book">Book a time</h2>
      <div className={styles.columns}>
        <div className={styles.choices}>
          {refused && (
            <p ref={refusedRef} role="alert" tabIndex={-1} className={`alert ${styles.refused}`}>
              {refused}
            </p>
          )}
          {data && start && !slot && (
            <p role="alert" className="alert">
              The start time you chose is no longer free. Choose another one.
            </p>
          )}
          {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
          {!data && error === null && <p role="status">Loading free times…</p>}
          {data && (
            <>
              <AvailabilityCalendar
                days={data.days}
                selected={day?.date}
                onSelect={(next) => choose({ date: next, start: null, minutes })}
              />
              {(from || nextFrom! <= lastDate!) && (
                <div className={styles.paging}>
                  <button
                    type="button"
                    className="button button-outline"
                    disabled={!from}
                    onClick={() => {
                      const earlier = addDays(data.days[0]!.date, -WINDOW_DAYS);
                      setFrom(earlier > todayIn(data.timeZone) ? earlier : undefined);
                    }}
                  >
                    Earlier dates
                  </button>
                  <button
                    type="button"
                    className="button button-outline"
                    disabled={nextFrom! > lastDate!}
                    onClick={() => setFrom(nextFrom!)}
                  >
                    Later dates
                  </button>
                </div>
              )}
              {!day ? (
                <p>There is no free time on these dates.</p>
              ) : day.slots.length === 0 ? (
                <p>There is no free time left on this day. Choose another one.</p>
              ) : (
                <SlotPicker
                  day={day}
                  selected={slot?.startAt}
                  onSelect={(startAt) => choose({ date: day.date, start: startAt, minutes })}
                />
              )}
              {slot && length !== undefined && (
                <Field
                  label="Length"
                  hint={
                    Number(minutes) > slot.maxDurationMinutes
                      ? `From this start the charger is free for ${formatDuration(slot.maxDurationMinutes)} at most.`
                      : undefined
                  }
                >
                  {(control) => (
                    <select
                      {...control}
                      value={length}
                      onChange={(event) => choose({ date: day!.date, start, minutes: event.target.value })}
                    >
                      {lengths.map((m) => (
                        <option key={m} value={m}>
                          {formatDuration(m)}, until {formatTime(endOf(slot, m))}
                        </option>
                      ))}
                    </select>
                  )}
                </Field>
              )}
              <p className="muted">All times are local to the charger ({data.timeZone}).</p>
            </>
          )}
        </div>
        <BookingSummary
          charger={charger}
          connectorName={connectorName}
          time={
            slot && length !== undefined
              ? {
                  startAt: slot.startAt,
                  minutes: length,
                  localStart: slot.localStart,
                  localEnd: endOf(slot, length).toISOString().slice(0, 19),
                }
              : null
          }
          onRefused={handleRefused}
        />
      </div>
    </section>
  );
}
