import { useCallback, useRef, useState } from 'react';
import { errorMessage } from '../../api/errorMessage';
import { ApiError } from '../../api/errors';
import { useApiData } from '../../api/useApiData';
import Field from '../../components/Field';
import Form, { text, type FieldErrors } from '../../components/Form';
import LoadError from '../../components/LoadError';
import { formatDuration } from '../search/labels';
import {
  addBlock,
  closeCharger,
  DAYS,
  getAvailability,
  removeBlock,
  reopenCharger,
  saveAvailability,
  type Availability,
  type Block,
  type Day,
  type Listing,
  type OpenHours,
} from './api';
import styles from './AvailabilityStep.module.css';
import shared from '../../components/Page.module.css';
import { dayName, formatLocal } from './labels';
import { validateHours } from './validation';

const HALF_HOURS = Array.from(
  { length: 49 },
  (_, i) => `${String(Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`,
);

const everyDay = (start: string, end: string) => DAYS.map((dayOfWeek) => ({ dayOfWeek, start, end }));

interface Props {
  listing: Listing;
  /** Weekly hours follow the listing: they can't change while it is under review or suspended. */
  editable: boolean;
  submitLabel: string;
  /** Called after the weekly hours were saved. Returns the message to show if the form stays open. */
  onScheduleSaved: () => Promise<string | void>;
}

/** Weekly hours and booking rules, then blocked dates and a temporary closure, which each save on their own. */
export default function AvailabilityStep({ listing, editable, submitLabel, onScheduleSaved }: Props) {
  const { id } = listing;
  const load = useCallback(() => getAvailability(id), [id]);
  const { data: availability, setData: setAvailability, error, reload } = useApiData(load);

  if (error !== null) return <LoadError message={errorMessage(error)} onRetry={reload} />;
  if (!availability) return <p role="status">Loading the opening hours…</p>;
  return (
    <>
      {availability.bookingsOutsideSchedule > 0 && (
        <p className="notice">
          {availability.bookingsOutsideSchedule === 1
            ? '1 booking you already have is outside these hours. It stays valid.'
            : `${availability.bookingsOutsideSchedule} bookings you already have are outside these hours. They stay valid.`}
        </p>
      )}
      {editable ? (
        <ScheduleForm
          availability={availability}
          submitLabel={submitLabel}
          onSubmit={async (hours, rules) => {
            setAvailability(await saveAvailability(id, hours, rules));
            return onScheduleSaved();
          }}
        />
      ) : (
        <>
          <p>Weekly hours can’t be changed right now. You can still block dates or close the charger.</p>
          <WeeklyHours hours={availability.weeklyWindows} />
        </>
      )}
      <BlockedDates listingId={id} availability={availability} onChange={setAvailability} />
      <Closure listingId={id} availability={availability} onChange={setAvailability} />
    </>
  );
}

/** The saved weekly hours as text. */
export function WeeklyHours({ hours }: { hours: OpenHours[] }) {
  if (hours.length === 0) return <p>No opening hours yet.</p>;
  return (
    <dl className={styles.week}>
      {DAYS.map((day) => (
        <div key={day}>
          <dt>{dayName(day)}</dt>
          <dd>
            {hours
              .filter(({ dayOfWeek }) => dayOfWeek === day)
              .map(({ start, end }) => `${start} to ${end}`)
              .join(', ') || 'Closed'}
          </dd>
        </div>
      ))}
    </dl>
  );
}

interface ScheduleFormProps {
  availability: Availability;
  submitLabel: string;
  onSubmit: (hours: OpenHours[], rules: Availability['bookingRules']) => Promise<string | void>;
}

function ScheduleForm({ availability, submitLabel, onSubmit }: ScheduleFormProps) {
  const { bookingRules: rules, platformLimits: limits } = availability;
  const [hours, setHours] = useState<(OpenHours & { key: number })[]>(() =>
    availability.weeklyWindows.map((window, key) => ({ ...window, key })),
  );
  const nextKey = useRef(hours.length);

  type Changed = (...names: string[]) => void;

  function replace(next: OpenHours[], changed: Changed) {
    setHours(next.map((window) => ({ ...window, key: nextKey.current++ })));
    // Errors belong to a position in the list, and the positions have moved.
    changed(...hours.flatMap((_, index) => [`customWindows[${index}].start`, `customWindows[${index}].end`]));
  }

  const edit = (index: number, change: Partial<OpenHours>) =>
    setHours(hours.map((window, i) => (i === index ? { ...window, ...change } : window)));

  function addHours(day: Day, changed: Changed) {
    const last = hours.filter(({ dayOfWeek }) => dayOfWeek === day).at(-1);
    const start = last && last.end < '22:00' ? last.end : '08:00';
    replace([...hours, { dayOfWeek: day, start, end: '22:00' }], changed);
  }

  const copyToAll = (day: Day, changed: Changed) =>
    replace(
      DAYS.flatMap((dayOfWeek) => hours.filter((w) => w.dayOfWeek === day).map((w) => ({ ...w, dayOfWeek }))),
      changed,
    );

  function validate(data: FormData): FieldErrors {
    const errors = validateHours(hours);
    const min = Number(text(data, 'minBookingMinutes')) || limits.minDurationMinutes;
    const max = Number(text(data, 'maxBookingMinutes')) || limits.maxDurationMinutes;
    if (max < min) errors.maxBookingMinutes = 'This must not be shorter than the shortest booking.';
    const days = Number(text(data, 'advanceBookingDays')) || limits.advanceBookingDays;
    if (Number(text(data, 'minNoticeMinutes')) >= days * 1440) {
      errors.minNoticeMinutes = 'This must be shorter than how far ahead drivers can book.';
    }
    return errors;
  }

  const durations = [30, 60, 90, 120, 180, 240, 360, 480, 720, 1440].filter(
    (minutes) => minutes >= limits.minDurationMinutes && minutes <= limits.maxDurationMinutes,
  );
  const inDays = (days: number) => `${days} ${days === 1 ? 'day' : 'days'}`;
  const inTime = (minutes: number) => (minutes % 1440 ? formatDuration(minutes) : inDays(minutes / 1440));
  const rule = (
    name: keyof typeof rules,
    label: string,
    standard: number,
    choices: number[],
    format: (value: number) => string,
    error?: string,
  ) => {
    const current = rules[name];
    const values = [...new Set([...choices, ...(current === undefined ? [] : [current])])].sort((a, b) => a - b);
    return (
      <Field label={label} error={error}>
        {(control) => (
          <select {...control} name={name} defaultValue={current ?? ''}>
            <option value="">EVShare standard ({format(standard)})</option>
            {values.map((value) => (
              <option key={value} value={value}>
                {format(value)}
              </option>
            ))}
          </select>
        )}
      </Field>
    );
  };

  return (
    <Form
      submitLabel={submitLabel}
      pendingLabel="Saving…"
      validate={validate}
      onSubmit={async (data) => {
        if (hours.length === 0) {
          throw new ApiError(0, {
            code: 'NO_AVAILABILITY_WINDOWS',
            message: 'Add opening hours for at least one day.',
            fieldErrors: [],
          });
        }
        const number = (name: string) => (text(data, name) === '' ? undefined : Number(text(data, name)));
        return onSubmit(
          hours.map(({ dayOfWeek, start, end }) => ({ dayOfWeek, start, end })),
          {
            minBookingMinutes: number('minBookingMinutes'),
            maxBookingMinutes: number('maxBookingMinutes'),
            advanceBookingDays: number('advanceBookingDays'),
            minNoticeMinutes: number('minNoticeMinutes'),
          },
        );
      }}
    >
      {(errors, changed) => (
        <>
          <div className={styles.schedule}>
            <h3>Weekly opening hours</h3>
            <p>Drivers can book only inside these hours. Times are in the charger’s time zone, {availability.timeZone}.</p>
            {hours.length === 0 && (
              <div className={shared.actions}>
                <p>Start with the same hours every day, or add hours to single days.</p>
                <button type="button" className="button button-outline" onClick={() => replace(everyDay('06:00', '22:00'), changed)}>
                  Every day 06:00 to 22:00
                </button>
                <button type="button" className="button button-outline" onClick={() => replace(everyDay('00:00', '24:00'), changed)}>
                  Every day, day and night
                </button>
              </div>
            )}
            {DAYS.map((day) => {
              const name = dayName(day);
              const windows = hours.flatMap((window, index) => (window.dayOfWeek === day ? [{ window, index }] : []));
              return (
                <fieldset key={day} className={styles.day}>
                  <legend>{name}</legend>
                  {windows.length === 0 && <p className="muted">Closed</p>}
                  {windows.map(({ window, index }, position) => {
                    const which = windows.length > 1 ? `${name}, hours ${position + 1}` : name;
                    const time = (part: 'start' | 'end', label: string, times: string[]) => {
                      const error = errors[`customWindows[${index}].${part}`];
                      return (
                        <select
                          name={`customWindows[${index}].${part}`}
                          aria-label={`${which}: ${label}`}
                          aria-invalid={Boolean(error)}
                          aria-describedby={error && `hours-${index}-error`}
                          value={window[part]}
                          onChange={(event) => edit(index, { [part]: event.target.value })}
                        >
                          {times.map((value) => (
                            <option key={value}>{value}</option>
                          ))}
                        </select>
                      );
                    };
                    const error =
                      errors[`customWindows[${index}].start`] ?? errors[`customWindows[${index}].end`];
                    return (
                      <div key={window.key} className={styles.window}>
                        {time('start', 'opens', HALF_HOURS.slice(0, -1))}
                        <span>to</span>
                        {time('end', 'closes', HALF_HOURS.slice(1))}
                        <button
                          type="button"
                          className={styles.small}
                          aria-label={`Remove ${which}`}
                          onClick={() => replace(hours.filter((_, i) => i !== index), changed)}
                        >
                          Remove
                        </button>
                        {error && (
                          <p id={`hours-${index}-error`} className={shared.error}>
                            {error}
                          </p>
                        )}
                      </div>
                    );
                  })}
                  <div className={styles.dayActions}>
                    <button type="button" className={styles.small} aria-label={`Add hours on ${name}`} onClick={() => addHours(day, changed)}>
                      Add hours
                    </button>
                    {windows.length > 0 && (
                      <button
                        type="button"
                        className={styles.small}
                        aria-label={`Copy ${name} to every day`}
                        onClick={() => copyToAll(day, changed)}
                      >
                        Copy to every day
                      </button>
                    )}
                  </div>
                </fieldset>
              );
            })}
          </div>
          <h3>Booking rules</h3>
          <div className={shared.pair}>
            {rule('minBookingMinutes', 'Shortest booking', limits.minDurationMinutes, durations, formatDuration, errors.minBookingMinutes)}
            {rule('maxBookingMinutes', 'Longest booking', limits.maxDurationMinutes, durations, formatDuration, errors.maxBookingMinutes)}
            {rule(
              'minNoticeMinutes',
              'Notice you need',
              limits.minNoticeMinutes,
              [30, 60, 120, 240, 720, 1440, 2880].filter((minutes) => minutes >= limits.minNoticeMinutes),
              inTime,
              errors.minNoticeMinutes,
            )}
            {rule(
              'advanceBookingDays',
              'How far ahead drivers can book',
              limits.advanceBookingDays,
              [1, 3, 7, 14, 30, 60, 90].filter((days) => days <= limits.advanceBookingDays),
              inDays,
              errors.advanceBookingDays,
            )}
          </div>
        </>
      )}
    </Form>
  );
}

interface SectionProps {
  listingId: number;
  availability: Availability;
  onChange: (next: Availability) => void;
}

const blockTime = ({ startDate, endDate, localStart, localEnd }: Block) =>
  startDate
    ? startDate === endDate || !endDate
      ? `${formatLocal(startDate)}, all day`
      : `${formatLocal(startDate)} to ${formatLocal(endDate)}`
    : `${formatLocal(localStart)} to ${formatLocal(localEnd)}`;

function BlockedDates({ listingId, availability, onChange }: SectionProps) {
  const [wholeDays, setWholeDays] = useState(true);
  const [removing, setRemoving] = useState<number | null>(null);
  const [failure, setFailure] = useState('');
  const headingRef = useRef<HTMLHeadingElement>(null);
  const { blocks } = availability;

  async function remove(blockId: number) {
    if (removing !== null) return;
    setRemoving(blockId);
    setFailure('');
    try {
      await removeBlock(listingId, blockId);
      onChange({ ...availability, blocks: blocks.filter(({ id }) => id !== blockId) });
      headingRef.current?.focus();
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setRemoving(null);
    }
  }

  return (
    <section className={shared.section} aria-labelledby="blocked">
      <h3 id="blocked" ref={headingRef} tabIndex={-1} className={styles.heading}>
        Blocked dates
      </h3>
      <p>Days or hours when nobody can book, such as holidays or repairs.</p>
      {failure && (
        <p role="alert" className="alert">
          {failure}
        </p>
      )}
      {blocks.length > 0 && (
        <ul className={shared.rows}>
          {blocks.map((block) => (
            <li key={block.id}>
              <div>
                {blockTime(block)}
                <p className="muted">
                  {[block.type === 'HOLIDAY' ? 'Holiday' : 'Blocked', block.reason].filter(Boolean).join(': ')}
                </p>
              </div>
              <button
                type="button"
                className={styles.small}
                aria-label={`Remove ${blockTime(block)}`}
                aria-disabled={removing !== null}
                onClick={() => void remove(block.id)}
              >
                {removing === block.id ? 'Removing…' : 'Remove'}
              </button>
            </li>
          ))}
        </ul>
      )}
      <Form
        submitLabel="Block this time"
        pendingLabel="Saving…"
        resetOnSuccess
        validate={(data) => {
          const [start, end] = wholeDays ? ['startDate', 'endDate'] : ['startAt', 'endAt'];
          const from = text(data, start!);
          const to = text(data, end!);
          const onGrid = (value: string) => wholeDays || /:(00|30)$/.test(value);
          return {
            [start!]: !from
              ? 'Choose when it starts.'
              : onGrid(from)
                ? undefined
                : 'Choose a time on the hour or half hour.',
            [end!]: !to
              ? wholeDays
                ? undefined
                : 'Choose when it ends.'
              : to < from || (!wholeDays && to === from)
                ? 'This must be after the start.'
                : onGrid(to)
                  ? undefined
                  : 'Choose a time on the hour or half hour.',
          };
        }}
        onSubmit={async (data) => {
          const value = (name: string) => text(data, name) || undefined;
          const block = await addBlock(listingId, {
            type: text(data, 'type') as Block['type'],
            startDate: value('startDate'),
            endDate: value('endDate'),
            startAt: value('startAt'),
            endAt: value('endAt'),
            reason: value('reason'),
          });
          const from = (b: Block) => b.localStart;
          onChange({ ...availability, blocks: [...blocks, block].sort((a, b) => from(a).localeCompare(from(b))) });
          return 'The time is blocked.';
        }}
      >
        {(errors) => (
          <>
            <label className={shared.check}>
              <input type="checkbox" checked={wholeDays} onChange={(event) => setWholeDays(event.target.checked)} />
              <span>Whole days</span>
            </label>
            {/* Separate keys: a date must not turn into a date with time. */}
            <div className={shared.pair} key={String(wholeDays)}>
              <Field label={wholeDays ? 'First day' : 'From'} error={errors.startDate ?? errors.startAt}>
                {(control) =>
                  wholeDays ? (
                    <input {...control} type="date" name="startDate" />
                  ) : (
                    <input {...control} type="datetime-local" step={1800} name="startAt" />
                  )
                }
              </Field>
              <Field label={wholeDays ? 'Last day (optional)' : 'Until'} error={errors.endDate ?? errors.endAt}>
                {(control) =>
                  wholeDays ? (
                    <input {...control} type="date" name="endDate" />
                  ) : (
                    <input {...control} type="datetime-local" step={1800} name="endAt" />
                  )
                }
              </Field>
            </div>
            <div className={shared.pair}>
              <Field label="Kind">
                {(control) => (
                  <select {...control} name="type" defaultValue="BLOCKED">
                    <option value="BLOCKED">Blocked</option>
                    <option value="HOLIDAY">Holiday</option>
                  </select>
                )}
              </Field>
              <Field label="Note for yourself (optional)" error={errors.reason}>
                {(control) => <input {...control} name="reason" maxLength={255} />}
              </Field>
            </div>
          </>
        )}
      </Form>
    </section>
  );
}

function Closure({ listingId, availability, onChange }: SectionProps) {
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState('');
  const { closure } = availability;

  async function reopen() {
    if (pending) return;
    setPending(true);
    setFailure('');
    try {
      onChange(await reopenCharger(listingId));
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setPending(false);
    }
  }

  return (
    <section className={shared.section} aria-labelledby="closure">
      <h3 id="closure">Close temporarily</h3>
      {closure ? (
        <>
          <p>
            <strong>
              Closed from {formatLocal(closure.localFrom)}
              {closure.localUntil ? ` until ${formatLocal(closure.localUntil)}` : ' until you reopen it'}.
            </strong>{' '}
            {closure.reason}
          </p>
          {failure && (
            <p role="alert" className="alert">
              {failure}
            </p>
          )}
          <div>
            <button type="button" className="button" aria-disabled={pending} onClick={() => void reopen()}>
              {pending ? 'Reopening…' : 'Reopen now'}
            </button>
          </div>
        </>
      ) : (
        <Form
          submitLabel="Close the charger"
          pendingLabel="Closing…"
          validate={() => ({})}
          onSubmit={async (data) => {
            onChange(await closeCharger(listingId, text(data, 'until') || undefined, text(data, 'reason') || undefined));
          }}
        >
          {(errors) => (
            <>
              <p>Stops new bookings from now. It isn’t possible while you have bookings in that time.</p>
              <div className={shared.pair}>
                <Field label="Until (optional)" hint="Empty: until you reopen it." error={errors.until}>
                  {(control) => <input {...control} type="datetime-local" name="until" />}
                </Field>
                <Field label="Note for yourself (optional)" error={errors.reason}>
                  {(control) => <input {...control} name="reason" maxLength={255} />}
                </Field>
              </div>
            </>
          )}
        </Form>
      )}
    </section>
  );
}
