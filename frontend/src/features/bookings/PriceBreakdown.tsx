import { formatMoney } from '../../lib/formatMoney';
import type { CancellationPolicy, PriceItem } from './api';
import styles from './PriceBreakdown.module.css';

interface Props {
  items: PriceItem[];
  total: number;
  currency: string;
}

/** The backend's price, line by line. */
export default function PriceBreakdown({ items, total, currency }: Props) {
  return (
    <dl className={styles.price}>
      {items.map((item) => (
        <div key={item.type}>
          <dt>
            {item.description}
            {item.type === 'TIME_CHARGE' &&
              `, ${item.quantity} ${item.quantity === 1 ? 'hour' : 'hours'} at ${formatMoney(item.unitAmount, currency)}`}
          </dt>
          <dd>{formatMoney(item.amount, currency)}</dd>
        </div>
      ))}
      <div className={styles.total}>
        <dt>Total</dt>
        <dd>{formatMoney(total, currency)}</dd>
      </div>
    </dl>
  );
}

const hours = (count: number) => `${count} ${count === 1 ? 'hour' : 'hours'}`;

export function CancellationTerms({ policy }: { policy: CancellationPolicy }) {
  return (
    <p className="muted">
      Cancel at least {hours(policy.fullRefundMinHours)} before the start for a full refund, or at least{' '}
      {hours(policy.partialRefundMinHours)} before for {policy.partialRefundPercent}%. After that there is no refund.
    </p>
  );
}
