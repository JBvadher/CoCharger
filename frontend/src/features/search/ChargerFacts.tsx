import { formatMoney } from '../../lib/formatMoney';
import type { ChargerDetail } from './api';
import styles from './ChargerFacts.module.css';
import { formatDuration, ratingLabel } from './labels';

const PARKING = { DRIVEWAY: 'Driveway', GARAGE: 'Garage', STREET: 'Street', CAR_PARK: 'Car park' };

/** Price, rating and area: what decides whether to look further. */
export function ChargerKeyFacts({ charger }: { charger: ChargerDetail }) {
  const { pricing } = charger;
  return (
    <div>
      <p className={styles.price}>
        <strong>{formatMoney(pricing.hourlyRate, pricing.currency)}</strong> per hour
        {pricing.minimumPrice !== undefined &&
          `, at least ${formatMoney(pricing.minimumPrice, pricing.currency)} per booking`}
      </p>
      <p>{ratingLabel(charger)}</p>
      <p className="muted">
        {[charger.area, charger.city].filter(Boolean).join(', ')}. The exact address is shared after a confirmed
        booking.
      </p>
    </div>
  );
}

interface Props {
  charger: ChargerDetail;
  connectorName: (code: string) => string;
}

export function ChargerFacts({ charger, connectorName }: Props) {
  const { bookingRules } = charger;
  const facts: [string, string | undefined][] = [
    ['Power', `${charger.powerKw} kW ${charger.chargerType}`],
    ['Connector', charger.connectorTypes.map(connectorName).join(', ')],
    ['Cable', charger.tetheredCable ? 'Attached to the charger' : 'Bring your own'],
    ['Charging points', String(charger.numberOfConnectors)],
    ['Charger model', [charger.manufacturer, charger.model].filter(Boolean).join(' ')],
    ['Parking', [PARKING[charger.parkingType], charger.parkingDetails].filter(Boolean).join('. ')],
    [
      'Booking length',
      `${formatDuration(bookingRules.minDurationMinutes)} to ${formatDuration(bookingRules.maxDurationMinutes)}`,
    ],
    ['Amenities', charger.amenities.map(({ name }) => name).join(', ')],
    ['House rules', charger.houseRules],
    ['Host', `${charger.host.displayName}, member since ${charger.host.memberSince.slice(0, 4)}`],
  ];

  return (
    <dl className={styles.facts}>
      {facts.map(
        ([term, value]) =>
          value && (
            <div key={term}>
              <dt>{term}</dt>
              <dd>{value}</dd>
            </div>
          ),
      )}
    </dl>
  );
}
