import { useRef, useState, type FormEvent, type ReactNode } from 'react';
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
  /** `changed` is for entries set from code, which fire no change event: it names the fields that changed. */
  children: (errors: FieldErrors, changed: (...names: string[]) => void) => ReactNode;
}

/** Trimmed text of one field. */
export function text(data: FormData, name: string): string {
  return String(data.get(name) ?? '').trim();
}

/**
 * Checks the fields, sends once, and shows progress, success and errors. Input names match the API's
 * field names, so field errors from the server land on the right input. While it has unsaved changes the
 * form element carries `data-dirty` (see lib/unsavedChanges.ts).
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
  const formRef = useRef<HTMLFormElement>(null);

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
      delete form.dataset.dirty;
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

  /** A corrected entry loses its error until the next check. */
  function changed(...names: string[]) {
    formRef.current!.dataset.dirty = 'true';
    setSuccess('');
    setErrors((current) => ({ ...current, ...Object.fromEntries(names.map((name) => [name, undefined])) }));
  }

  return (
    <form
      ref={formRef}
      className={styles.form}
      onSubmit={handleSubmit}
      onChange={(event) => changed((event.target as EventTarget as HTMLInputElement).name)}
      noValidate
    >
      {children(errors, changed)}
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
