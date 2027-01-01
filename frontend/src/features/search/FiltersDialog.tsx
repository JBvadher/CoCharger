import { useState, type FormEvent } from 'react';
import Field from '../../components/Field';
import Modal from '../../components/Modal';
import { todayIn } from '../../lib/localTime';
import type { Option } from './api';
import styles from './FiltersDialog.module.css';
import { formatDuration } from './labels';
import { FILTERS, type Changes } from './searchParams';

interface Props {
  params: URLSearchParams;
  connectorTypes: Option[];
  amenities: Option[];
  onApply: (changes: Changes) => void;
  onClose: () => void;
}

const HALF_HOURS = Array.from(
  { length: 48 },
  (_, i) => `${String(Math.floor(i / 2)).padStart(2, '0')}:${i % 2 ? '30' : '00'}`,
);
const DURATIONS = [30, 60, 90, 120, 180, 240, 360, 480, 720];
const RATINGS = ['3', '4', '4.5'];

type Errors = Partial<Record<(typeof FILTERS)[number], string>>;

export function checkFilters(data: FormData): Errors {
  const errors: Errors = {};
  const value = (name: string) => String(data.get(name) ?? '');
  for (const [min, max] of [
    ['minPrice', 'maxPrice'],
    ['minPowerKw', 'maxPowerKw'],
  ] as const) {
    if (value(min) && value(max) && Number(value(min)) > Number(value(max))) {
      errors[max] = 'This must not be lower than the minimum.';
    }
  }
  if (!value('availableDate') && (value('availableTime') || value('durationMinutes'))) {
    errors.availableDate = 'Choose a date for this time or length.';
  }
  return errors;
}

export default function FiltersDialog({ params, connectorTypes, amenities, onApply, onClose }: Props) {
  const [errors, setErrors] = useState<Errors>({});
  const initial = (name: string) => params.get(name) ?? '';

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    const found = checkFilters(data);
    setErrors(found);
    const [firstError] = Object.keys(found);
    if (firstError) {
      (form.elements.namedItem(firstError) as HTMLElement).focus();
      return;
    }
    onApply(Object.fromEntries(FILTERS.map((name) => [name, data.getAll(name).map(String)])));
  }

  const number = (name: (typeof FILTERS)[number], label: string, step: string) => (
    <Field label={label} error={errors[name]}>
      {(control) => (
        <input {...control} type="number" name={name} min="0" max="9999" step={step} defaultValue={initial(name)} />
      )}
    </Field>
  );

  const checkboxes = (name: 'connectorType' | 'amenity', legend: string, options: Option[]) =>
    options.length > 0 && (
      <fieldset className={styles.group}>
        <legend>{legend}</legend>
        <div className={styles.checks}>
          {options.map(({ code, name: optionName }) => (
            <label key={code}>
              <input type="checkbox" name={name} value={code} defaultChecked={params.getAll(name).includes(code)} />
              {optionName}
            </label>
          ))}
        </div>
      </fieldset>
    );

  return (
    <Modal title="Filters" onClose={onClose}>
      <form className={styles.form} onSubmit={handleSubmit}>
        <fieldset className={styles.group}>
          <legend>When you want to charge</legend>
          <Field label="Date" error={errors.availableDate}>
            {(control) => (
              <input
                {...control}
                type="date"
                name="availableDate"
                min={todayIn('Asia/Kolkata')}
                defaultValue={initial('availableDate')}
              />
            )}
          </Field>
          <div className={styles.pair}>
            <Field label="Start time">
              {(control) => (
                <select {...control} name="availableTime" defaultValue={initial('availableTime')}>
                  <option value="">Any time</option>
                  {HALF_HOURS.map((time) => (
                    <option key={time}>{time}</option>
                  ))}
                </select>
              )}
            </Field>
            <Field label="Length">
              {(control) => (
                <select {...control} name="durationMinutes" defaultValue={initial('durationMinutes')}>
                  <option value="">Any length</option>
                  {DURATIONS.map((minutes) => (
                    <option key={minutes} value={minutes}>
                      {formatDuration(minutes)}
                    </option>
                  ))}
                </select>
              )}
            </Field>
          </div>
        </fieldset>

        {checkboxes('connectorType', 'Connector (any of these)', connectorTypes)}

        <fieldset className={styles.group}>
          <legend>Charger</legend>
          <Field label="Charger type">
            {(control) => (
              <select {...control} name="chargerType" defaultValue={initial('chargerType')}>
                <option value="">AC or DC</option>
                <option value="AC">AC, for longer stays</option>
                <option value="DC">DC, fast charging</option>
              </select>
            )}
          </Field>
          <div className={styles.pair}>
            {number('minPowerKw', 'Minimum power (kW)', '0.1')}
            {number('maxPowerKw', 'Maximum power (kW)', '0.1')}
          </div>
        </fieldset>

        <fieldset className={styles.group}>
          <legend>Price and rating</legend>
          <div className={styles.pair}>
            {number('minPrice', 'Minimum ₹ per hour', '1')}
            {number('maxPrice', 'Maximum ₹ per hour', '1')}
          </div>
          <Field label="Rating" hint="Chargers without reviews are left out when you choose a rating.">
            {(control) => (
              <select {...control} name="minRating" defaultValue={initial('minRating')}>
                <option value="">Any rating</option>
                {RATINGS.map((rating) => (
                  <option key={rating} value={rating}>
                    {rating} or higher
                  </option>
                ))}
              </select>
            )}
          </Field>
        </fieldset>

        {checkboxes('amenity', 'Amenities (all of these)', amenities)}

        <div className={styles.actions}>
          <button
            type="button"
            className="button button-outline"
            onClick={() => onApply(Object.fromEntries(FILTERS.map((name) => [name, null])))}
          >
            Clear filters
          </button>
          <button type="submit" className="button">
            Show chargers
          </button>
        </div>
      </form>
    </Modal>
  );
}
