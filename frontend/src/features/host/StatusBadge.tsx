import type { Tone } from './labels';
import styles from './StatusBadge.module.css';

export default function StatusBadge({ label, tone }: { label: string; tone: Tone }) {
  return <span className={`${styles.badge} ${styles[tone]}`}>{label}</span>;
}
