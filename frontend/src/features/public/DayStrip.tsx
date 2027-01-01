import styles from './DayStrip.module.css';

const OPENS = 6;
const CLOSES = 24;

function hourLabel(hour: number): string {
  if (hour === 24) return 'midnight';
  if (hour === 12) return 'noon';
  return hour < 12 ? `${hour} am` : `${hour - 12} pm`;
}

const percent = (hours: number) => `${(hours / (CLOSES - OPENS)) * 100}%`;

/** A charger's day from 6 am to midnight: green is free, the rest is taken. */
export default function DayStrip({ free }: { free: [number, number][] }) {
  const label = free.map(([from, to]) => `${hourLabel(from)} to ${hourLabel(to)}`).join(', ');

  return (
    <div className={styles.strip} role="img" aria-label={`Free ${label}`}>
      {free.map(([from, to]) => (
        <span key={from} style={{ left: percent(from - OPENS), width: percent(to - from) }} />
      ))}
    </div>
  );
}

export function DayScale() {
  return (
    <div className={styles.scale} aria-hidden="true">
      {[6, 12, 18, 24].map((hour) => (
        <span key={hour}>{hourLabel(hour)}</span>
      ))}
    </div>
  );
}
