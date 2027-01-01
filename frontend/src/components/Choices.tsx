import { useId } from 'react';
import styles from './Choices.module.css';

interface Props {
  type: 'radio' | 'checkbox';
  legend: string;
  name: string;
  options: { value: string; label: string; hint?: string }[];
  selected: string[];
  hint?: string;
  error?: string;
  onChange?: (value: string) => void;
}

/** A group of radio buttons or checkboxes with one name. `selected` is the starting selection. */
export default function Choices({ type, legend, name, options, selected, hint, error, onChange }: Props) {
  const id = useId();
  return (
    <fieldset className={styles.group} aria-describedby={error && id}>
      <legend>{legend}</legend>
      {hint && <p className={styles.hint}>{hint}</p>}
      <div className={styles.options}>
        {options.map((option) => (
          <label key={option.value}>
            <input
              type={type}
              name={name}
              value={option.value}
              defaultChecked={selected.includes(option.value)}
              aria-invalid={Boolean(error)}
              onChange={onChange && (() => onChange(option.value))}
            />
            <span>
              {option.label}
              {option.hint && <small>{option.hint}</small>}
            </span>
          </label>
        ))}
      </div>
      {error && (
        <p id={id} className={styles.error}>
          {error}
        </p>
      )}
    </fieldset>
  );
}
