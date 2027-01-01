import { useCallback } from 'react';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import Field from '../../components/Field';
import Form, { text } from '../../components/Form';
import LoadError from '../../components/LoadError';
import Modal from '../../components/Modal';
import { formatMoney } from '../../lib/formatMoney';
import { formatPeriod } from '../../lib/localTime';
import { cancelBooking, previewCancellation, type Booking, type BookingDetail, type CancellationPreview } from './api';
import styles from './BookingPage.module.css';

interface Props {
  booking: Booking;
  onCancelled: (detail: BookingDetail) => void;
  onClose: () => void;
}

function refundText({ paidAmount, refundAmount, refundPercent, currency }: CancellationPreview) {
  if (paidAmount === 0) return 'You haven’t paid for this booking, so there is nothing to refund.';
  const paid = formatMoney(paidAmount, currency);
  if (refundAmount === 0) return `You paid ${paid}. It is too close to the start for a refund.`;
  return `You paid ${paid}. Cancelling now refunds ${formatMoney(refundAmount, currency)} (${refundPercent}%).`;
}

export default function CancelDialog({ booking, onCancelled, onClose }: Props) {
  const { reference } = booking;
  const { data: preview, error, reload } = useApiData(useCallback(() => previewCancellation(reference), [reference]));

  return (
    <Modal title="Cancel booking" onClose={onClose}>
      <div className={styles.dialog}>
        <p>
          {booking.chargerName}, {formatPeriod(booking.localStart, booking.localEnd)}
        </p>
        {preview ? (
          <>
            <p className="notice">{refundText(preview)}</p>
            {preview.paidAmount > 0 && <p className="muted">The refund is worked out again when you confirm.</p>}
            <Form
              submitLabel="Yes, cancel booking"
              pendingLabel="Cancelling…"
              validate={() => ({})}
              onSubmit={async (data) => onCancelled(await cancelBooking(reference, text(data, 'reason') || undefined))}
              actions={(pending) => (
                <button type="button" className="button button-outline" disabled={pending} onClick={onClose}>
                  Keep booking
                </button>
              )}
            >
              {(errors) => (
                <Field label="Reason (optional)" hint="The host can read it." error={errors.reason}>
                  {(control) => <textarea {...control} name="reason" rows={3} maxLength={500} />}
                </Field>
              )}
            </Form>
          </>
        ) : error !== null ? (
          <LoadError message={errorMessage(error)} onRetry={reload} />
        ) : (
          <p role="status">Checking your refund…</p>
        )}
      </div>
    </Modal>
  );
}
