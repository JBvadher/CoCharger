import { useState } from 'react';
import { Link } from 'react-router';
import { errorMessage } from '../../api/errorMessage';
import { formatMoney } from '../../lib/formatMoney';
import { changeListing, type Listing } from './api';
import styles from '../../components/Page.module.css';
import HostPhoto from './HostPhoto';
import { PARKING_TYPES, PROPERTY_TYPES } from './labels';
import overview from './ListingOverview.module.css';

interface Props {
  listing: Listing;
  /** The steps that still need something. */
  missing: { to: string; label: string }[];
  onSubmitted: (submitted: Listing) => void;
}

/** Everything in the listing on one page, with the submission while it is a draft or was rejected. */
export default function ListingOverview({ listing, missing, onSubmitted }: Props) {
  const [sending, setSending] = useState(false);
  const [failure, setFailure] = useState('');
  const { address, pricing, photos } = listing;
  const cover = photos.find((photo) => photo.cover);

  async function submit() {
    if (sending) return;
    setSending(true);
    setFailure('');
    try {
      onSubmitted(await changeListing(listing.id, 'submit'));
    } catch (reason) {
      setFailure(errorMessage(reason));
      setSending(false);
    }
  }

  const facts: [string, string | undefined][] = [
    ['Where', listing.propertyType && PROPERTY_TYPES[listing.propertyType]],
    ['Description', listing.description],
    [
      'Exact address (private)',
      address &&
        [
          address.addressLine1,
          address.addressLine2,
          address.locality,
          address.landmark && `Near ${address.landmark}`,
          `${address.city}, ${address.state} ${address.pinCode}`,
        ]
          .filter(Boolean)
          .join('\n'),
    ],
    ['How to get in (private)', listing.accessInstructions],
    [
      'Charger',
      [
        listing.chargerType,
        listing.powerKw !== undefined && `${listing.powerKw} kW`,
        listing.connectorTypes.join(', ').replaceAll('_', ' '),
        listing.chargerType && `${listing.numberOfConnectors} ${listing.numberOfConnectors === 1 ? 'connector' : 'connectors'}`,
        [listing.manufacturer, listing.model].filter(Boolean).join(' '),
        listing.tetheredCable && 'cable attached',
      ]
        .filter(Boolean)
        .join(' · '),
    ],
    [
      'Parking',
      [listing.parkingType && PARKING_TYPES[listing.parkingType], listing.parkingDetails].filter(Boolean).join('\n'),
    ],
    ['Amenities', listing.amenities.map(({ name }) => name).join(', ')],
    ['House rules', listing.houseRules],
    [
      'Price',
      pricing &&
        `${formatMoney(pricing.hourlyRate, pricing.currency)} per hour${
          pricing.minimumPrice ? `, at least ${formatMoney(pricing.minimumPrice, pricing.currency)} per booking` : ''
        }`,
    ],
  ];

  return (
    <>
      {(listing.status === 'DRAFT' || listing.status === 'REJECTED') && (
        <div className={overview.submit}>
          {listing.canSubmit ? (
            <p>Everything is filled in. After you submit, you can’t change the listing until EVShare has decided.</p>
          ) : (
            <div>
              <p>Still needed before you can submit:</p>
              <ul>
                {missing.map(({ to, label }) => (
                  <li key={to}>
                    <Link to={to}>{label}</Link>
                  </li>
                ))}
              </ul>
            </div>
          )}
          {failure && (
            <p role="alert" className="alert">
              {failure}
            </p>
          )}
          {listing.canSubmit && (
            <div>
              <button type="button" className="button" aria-disabled={sending} onClick={() => void submit()}>
                {sending ? 'Submitting…' : listing.status === 'REJECTED' ? 'Submit again' : 'Submit for approval'}
              </button>
            </div>
          )}
        </div>
      )}
      {cover && (
        <div className={overview.photo}>
          <HostPhoto key={cover.id} listingId={listing.id} photoId={cover.id} alt="Cover photo" />
          <p className="muted">
            {photos.length} {photos.length === 1 ? 'photo' : 'photos'}
          </p>
        </div>
      )}
      <dl className={styles.facts}>
        {facts.map(
          ([label, value]) =>
            value && (
              <div key={label}>
                <dt>{label}</dt>
                <dd>{value}</dd>
              </div>
            ),
        )}
      </dl>
    </>
  );
}
