import { useEffect, useState } from 'react';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import shared from '../../components/Page.module.css';
import { formatMoney } from '../../lib/formatMoney';
import { newIdempotencyKey, startPayment, verifyPayment, type BookingDetail, type PaymentSession } from './api';
import styles from './BookingPage.module.css';

const RECHECK_MS = 10_000;

interface Props {
  detail: BookingDetail;
  payBefore: string;
  onPaid: (detail: BookingDetail) => void;
  /** The booking may have changed on the server; the message says why. */
  onOutdated: (message?: string) => void;
}

/** Starts the payment of a held booking. Only the backend decides whether it was paid. */
export default function PaymentStep({ detail, payBefore, onPaid, onOutdated }: Props) {
  const { reference, totalAmount, currency } = detail.booking;
  const [idempotencyKey] = useState(newIdempotencyKey);
  const [session, setSession] = useState<PaymentSession | null>(null);
  const [pending, setPending] = useState(false);
  const [failure, setFailure] = useState('');

  async function run(action: () => Promise<void>) {
    if (pending) return;
    setPending(true);
    setFailure('');
    try {
      await action();
    } catch (error) {
      if (error instanceof ApiError && (error.code === 'BOOKING_HOLD_EXPIRED' || error.code === 'INVALID_BOOKING_STATE')) {
        onOutdated(errorMessage(error));
      } else {
        setFailure(errorMessage(error));
      }
    } finally {
      setPending(false);
    }
  }

  const start = () => run(async () => setSession(await startPayment(reference, idempotencyKey)));
  const payTest = ({ orderId, checkout }: PaymentSession) =>
    run(async () =>
      onPaid(
        await verifyPayment(reference, {
          orderId,
          paymentId: checkout.testPaymentId ?? '',
          signature: checkout.testSignature ?? '',
        }),
      ),
    );

  return (
    <section className={styles.pay} aria-labelledby="pay">
      <div className={shared.head}>
        <h2 id="pay">Pay to confirm</h2>
        <Countdown until={payBefore} onEnd={onOutdated} />
      </div>
      {!session ? (
        <>
          <p>The charger is held for you until the time runs out. Your booking is confirmed once the payment arrives.</p>
          <div>
            <button type="button" className="button" aria-disabled={pending} onClick={() => void start()}>
              {pending ? 'Starting the payment…' : `Pay ${formatMoney(totalAmount, currency)}`}
            </button>
          </div>
        </>
      ) : session.provider === 'FAKE' ? (
        <>
          <p role="status">
            The payment of {formatMoney(session.amount, session.currency)} has started. This is a test system, so no
            money moves.
          </p>
          <div>
            <button type="button" className="button" aria-disabled={pending} onClick={() => void payTest(session)}>
              {pending ? 'Confirming…' : 'Complete the test payment'}
            </button>
          </div>
        </>
      ) : (
        <p role="alert" className="alert">
          This page can’t open the payment provider yet. You have not been charged.
        </p>
      )}
      {failure && (
        <p role="alert" className="alert">
          {failure}
        </p>
      )}
    </section>
  );
}

/** Time left to pay. When it is over the server is asked, because this device's clock can be wrong. */
function Countdown({ until, onEnd }: { until: string; onEnd: () => void }) {
  const [now, setNow] = useState(Date.now);
  const left = Math.max(0, Math.ceil((Date.parse(until) - now) / 1000));
  const over = left === 0;

  useEffect(() => {
    if (over) return;
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, [over]);

  useEffect(() => {
    if (!over) return;
    onEnd();
    const timer = setInterval(onEnd, RECHECK_MS);
    return () => clearInterval(timer);
    // Not onEnd: it is a new function on every render.
  }, [over]);

  return (
    <p role="timer" className={styles.timer}>
      {over ? 'Checking the time left…' : `${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')} left to pay`}
    </p>
  );
}
