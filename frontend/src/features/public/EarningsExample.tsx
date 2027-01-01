import styles from './EarningsExample.module.css';

/** Fixed worked example from docs/business-rules.md (default 12% commission). Real earnings come from the backend. */
export default function EarningsExample() {
  return (
    <div className={`on-dark ${styles.receipt}`}>
      <h3>Example: a two-hour booking</h3>
      <dl>
        <div>
          <dt>Driver pays, 2 hours at ₹80</dt>
          <dd>₹160.00</dd>
        </div>
        <div>
          <dt>EVShare commission, 12%</dt>
          <dd>−₹19.20</dd>
        </div>
        <div className={styles.total}>
          <dt>You earn</dt>
          <dd>₹140.80</dd>
        </div>
      </dl>
      <p>Your electricity cost is yours to cover, so include it in your hourly price.</p>
    </div>
  );
}
