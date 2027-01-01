import styles from './StatusBadge.module.css';

export type Tone = 'live' | 'waiting' | 'attention' | 'plain';

export default function StatusBadge({ label, tone }: { label: string; tone: Tone }) {
  return <span className={`${styles.badge} ${styles[tone]}`}>{label}</span>;
}
