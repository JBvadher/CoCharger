import { useState, type FormEvent } from 'react';
import { Link } from 'react-router';
import Field from '../../components/Field';
import PageHeader from '../../components/PageHeader';
import styles from './ContactPage.module.css';

const TOPICS = ['Booking a charger', 'Hosting a charger', 'My account', 'Something else'];

export default function ContactPage() {
  const supportEmail = import.meta.env.VITE_SUPPORT_EMAIL?.trim();

  return (
    <>
      <title>Contact | EVShare</title>
      <PageHeader title="Contact us" intro="Tell us what you need help with. The FAQ covers the most common questions." />
      <div className="container section">
        {supportEmail ? (
          <ContactForm supportEmail={supportEmail} />
        ) : (
          <div className="prose">
            <h2>Our support inbox is not open yet</h2>
            <p>We will publish the address here before bookings open. Until then, the FAQ explains booking, refunds and hosting.</p>
            <p>
              <Link to="/faq" className="button">
                Read the FAQ
              </Link>
            </p>
          </div>
        )}
      </div>
    </>
  );
}

/** There is no contact API: the form opens the visitor's own email app with the message filled in. */
function ContactForm({ supportEmail }: { supportEmail: string }) {
  const [error, setError] = useState<string>();

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const data = new FormData(form);
    const message = String(data.get('message')).trim();
    if (!message) {
      setError('Write a message first.');
      (form.elements.namedItem('message') as HTMLTextAreaElement).focus();
      return;
    }
    setError(undefined);
    const subject = encodeURIComponent(`EVShare: ${String(data.get('topic'))}`);
    window.location.href = `mailto:${supportEmail}?subject=${subject}&body=${encodeURIComponent(message)}`;
  }

  return (
    <form className={styles.form} onSubmit={handleSubmit} noValidate>
      <Field label="Topic">
        {(control) => (
          <select {...control} name="topic">
            {TOPICS.map((topic) => (
              <option key={topic}>{topic}</option>
            ))}
          </select>
        )}
      </Field>
      <Field label="Message" hint="Leave out passwords, bank details and card numbers." error={error}>
        {(control) => <textarea {...control} name="message" rows={6} maxLength={1500} />}
      </Field>
      <button type="submit" className="button">
        Open in my email app
      </button>
      <p className="muted">
        Or write to <a href={`mailto:${supportEmail}`}>{supportEmail}</a>
      </p>
    </form>
  );
}
