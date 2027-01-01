import { Link, type To } from 'react-router';
import { formatMoney } from '../../lib/formatMoney';
import type { ChargerSummary } from './api';
import styles from './ChargerCard.module.css';
import ChargerPhoto from './ChargerPhoto';
import { ratingLabel } from './labels';

interface Props {
  charger: ChargerSummary;
  connectorName: (code: string) => string;
  availability: string;
  /** What distances are measured from; null is the visitor. */
  distanceFrom: string | null;
  to: To;
  onHighlight: (id: number | null) => void;
}

export default function ChargerCard({ charger, connectorName, availability, distanceFrom, to, onHighlight }: Props) {
  const place = [charger.area, charger.city].filter(Boolean).join(', ');

  return (
    <li
      className={styles.card}
      onMouseEnter={() => onHighlight(charger.id)}
      onMouseLeave={() => onHighlight(null)}
      onFocus={() => onHighlight(charger.id)}
      onBlur={() => onHighlight(null)}
    >
      <ChargerPhoto chargerId={charger.id} photoId={charger.coverPhotoId} alt="" />
      <div className={styles.text}>
        <h3>
          <Link to={to} className={styles.link}>
            {charger.name}
          </Link>
        </h3>
        <p className="muted">
          {place}
          {charger.distanceKm !== undefined && `, about ${charger.distanceKm} km ${distanceFrom ? `from ${distanceFrom}` : 'away'}`}
        </p>
        <p>
          {charger.powerKw} kW {charger.chargerType}, {charger.connectorTypes.map(connectorName).join(', ')}
        </p>
        <p className="muted">{ratingLabel(charger)}</p>
        <p className={availability.startsWith('Free') ? styles.free : 'muted'}>{availability}</p>
        <p className={styles.price}>
          <strong>{formatMoney(charger.pricing.hourlyRate, charger.pricing.currency)}</strong> per hour
        </p>
      </div>
    </li>
  );
}
