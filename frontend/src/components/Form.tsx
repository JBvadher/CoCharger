import { useState, type FormEvent, type ReactNode } from 'react';
import { errorMessage } from '../api/errorMessage';
import { ApiError } from '../api/errors';
import styles from './Form.module.css';

export type FieldErrors = Record<string, string | undefined>;

interface Props {
  submitLabel: string;
  pendingLabel: string;
  validate: (data: FormData) => FieldErrors;
  /** Resolves to the success message to show, if the form stays on screen. */
  onSubmit: (data: FormData) => Promise<string | void>;
  /** Empties the fields after success (passwords). */
  resetOnSuccess?: boolean;
  /** Extra buttons next to the submit button. */
  actions?: (pending: boolean) => ReactNode;
  children: (errors: FieldErrors) => ReactNode;
}

/** Trimmed text of one field. */
export function text(data: FormData, name: string): string {
  return String(data.get(name) ?? '').trim();
}

/**
 * Checks the fields, sends once, and shows progress, success and errors. Input names match the API's
 * field names, so field errors from the server land on the right input.
 */
export default function Form({
  submitLabel,
  pendingLabel,
  validate,
  onSubmit,
  resetOnSuccess,
  actions,
  children,
}: Props) {
  const [errors, setErrors] = useState<FieldErrors>({});
  const [failure, setFailure] = useState('');
  const [success, setSuccess] = useState('');
  const [pending, setPending] = useState(false);

  function showFieldErrors(form: HTMLFormElement, found: FieldErrors): boolean {
    setErrors(found);
    const first = [...form.elements].find((element) => found[(element as HTMLInputElement).name]);
    (first as HTMLElement | undefined)?.focus();
    return first !== undefined;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (pending) return;
    const form = event.currentTarget;
    const data = new FormData(form);
    setFailure('');
    setSuccess('');
    if (showFieldErrors(form, validate(data))) return;

    setPending(true);
    try {
      const message = await onSubmit(data);
      if (resetOnSuccess) form.reset();
      setSuccess(message ?? '');
    } catch (error) {
      const fields = error instanceof ApiError ? error.fieldErrors : [];
      const shown = showFieldErrors(form, Object.fromEntries(fields.map((f) => [f.field, f.message])));
      if (!shown) setFailure(errorMessage(error));
    } finally {
      setPending(false);
    }
  }

  return (
    <form className={styles.form} onSubmit={handleSubmit} onChange={() => setSuccess('')} noValidate>
      {children(errors)}
      {failure && (
        <p role="alert" className="alert">
          {failure}
        </p>
      )}
      <div className={styles.actions}>
        <button type="submit" className="button" aria-disabled={pending}>
          {pending ? pendingLabel : submitLabel}
        </button>
        {actions?.(pending)}
      </div>
      <p role="status" className={styles.success}>
        {success}
      </p>
    </form>
  );
}
