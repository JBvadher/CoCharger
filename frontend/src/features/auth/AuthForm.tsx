import { useState, type FormEvent, type ReactNode } from 'react';
import styles from './AuthForm.module.css';
import type { FieldErrors } from './validation';

interface Props {
  title: string;
  notice: string;
  submitLabel: string;
  validate: (data: FormData) => FieldErrors;
  children: (errors: FieldErrors) => ReactNode;
  footer: ReactNode;
}

/**
 * Frame shared by the login and registration shells: validates, focuses the first invalid field,
 * and says plainly that nothing is sent. The auth API is connected in the frontend authentication prompt.
 */
export default function AuthForm({ title, notice, submitLabel, validate, children, footer }: Props) {
  const [errors, setErrors] = useState<FieldErrors>({});
  const [checked, setChecked] = useState(false);

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const found = validate(new FormData(form));
    const firstInvalid = Object.keys(found)[0];
    setErrors(found);
    setChecked(!firstInvalid);
    if (firstInvalid) (form.elements.namedItem(firstInvalid) as HTMLInputElement).focus();
  }

  return (
    <div className={`container section ${styles.page}`}>
      <h1>{title}</h1>
      <p className="notice">{notice}</p>
      <form className={styles.form} onSubmit={handleSubmit} noValidate>
        {children(errors)}
        <button type="submit" className="button">
          {submitLabel}
        </button>
        <p role="status">{checked && 'Your entries look right, but accounts are not open yet. Nothing was sent or saved.'}</p>
      </form>
      <p>{footer}</p>
    </div>
  );
}
