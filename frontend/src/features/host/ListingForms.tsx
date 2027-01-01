import { lazy, Suspense, useRef, useState } from 'react';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import Choices from '../../components/Choices';
import Field from '../../components/Field';
import Form, { text } from '../../components/Form';
import LoadError from '../../components/LoadError';
import { shortName } from '../search/labels';
import { listAmenities, listConnectorTypes } from '../search/api';
import { createListing, saveListing, type ChargerType, type Listing, type ListingInput } from './api';
import styles from '../../components/Page.module.css';
import { PARKING_TYPES, PROPERTY_TYPES } from './labels';
import {
  POWER_RANGE,
  validateAmenities,
  validateBasics,
  validateLocation,
  validatePrice,
  validateSpecifications,
} from './validation';

const LocationMap = lazy(() => import('./LocationMap'));

export interface ListingStepProps {
  listing: Listing;
  submitLabel: string;
  /** Shows the saved state. Returns the message to show if the form stays open. */
  onSaved: (saved: Listing) => string | void;
}

/** Every step sends only its own fields; undefined clears a field. */
const optional = (data: FormData, name: string) => text(data, name) || undefined;
const options = (labels: Record<string, string>) => Object.entries(labels).map(([value, label]) => ({ value, label }));

function readBasics(data: FormData): ListingInput {
  return {
    name: text(data, 'name'),
    propertyType: text(data, 'propertyType'),
    description: text(data, 'description'),
  };
}

interface BasicsProps extends Omit<ListingStepProps, 'listing'> {
  /** Null creates the listing as a draft. */
  listing: Listing | null;
}

export function BasicsStep({ listing, submitLabel, onSaved }: BasicsProps) {
  return (
    <Form
      submitLabel={submitLabel}
      pendingLabel="Saving…"
      validate={validateBasics}
      onSubmit={async (data) =>
        onSaved(await (listing ? saveListing(listing.id, readBasics(data)) : createListing(readBasics(data))))
      }
    >
      {(errors) => (
        <>
          <Field
            label="Name of the listing"
            hint="For example: Indiranagar driveway, Type 2. Drivers see this, so leave out the house number."
            error={errors.name}
          >
            {(control) => <input {...control} name="name" maxLength={100} defaultValue={listing?.name ?? ''} />}
          </Field>
          <Field label="Where is the charger?" error={errors.propertyType}>
            {(control) => (
              <select {...control} name="propertyType" defaultValue={listing?.propertyType ?? ''}>
                <option value="">Choose one</option>
                {options(PROPERTY_TYPES).map(({ value, label }) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            )}
          </Field>
          <Field
            label="Description"
            hint="What makes it easy to use? Mention the cable, the parking space and anything a visitor should know."
            error={errors.description}
          >
            {(control) => (
              <textarea
                {...control}
                name="description"
                rows={5}
                maxLength={2000}
                defaultValue={listing?.description ?? ''}
              />
            )}
          </Field>
        </>
      )}
    </Form>
  );
}

export function LocationStep({ listing, submitLabel, onSaved }: ListingStepProps) {
  const { address } = listing;
  const [latitude, setLatitude] = useState(String(address?.latitude ?? ''));
  const [longitude, setLongitude] = useState(String(address?.longitude ?? ''));
  const [locating, setLocating] = useState(false);
  const [problem, setProblem] = useState('');
  const fields = useRef<HTMLDivElement>(null);

  const valid = latitude !== '' && longitude !== '' && Math.abs(+latitude) <= 90 && Math.abs(+longitude) <= 180;

  function pick(lat: number, lng: number, changed: (...names: string[]) => void) {
    setProblem('');
    setLatitude(lat.toFixed(6));
    setLongitude(lng.toFixed(6));
    changed('latitude', 'longitude');
  }

  function locate(changed: (...names: string[]) => void) {
    const failed = () => {
      setLocating(false);
      setProblem('Your location is not available. Allow it in the browser, or mark the charger on the map.');
    };
    if (!navigator.geolocation) return failed();
    setLocating(true);
    navigator.geolocation.getCurrentPosition(
      ({ coords }) => {
        setLocating(false);
        if (fields.current) pick(coords.latitude, coords.longitude, changed);
      },
      failed,
      { enableHighAccuracy: true, timeout: 15_000 },
    );
  }

  const line = (name: string, label: string, value: string | undefined, maxLength: number, error?: string, hint?: string) => (
    <Field label={label} error={error} hint={hint}>
      {(control) => <input {...control} name={name} maxLength={maxLength} defaultValue={value ?? ''} />}
    </Field>
  );

  return (
    <Form
      submitLabel={submitLabel}
      pendingLabel="Saving…"
      validate={validateLocation}
      onSubmit={async (data) =>
        onSaved(
          await saveListing(listing.id, {
            addressLine1: text(data, 'addressLine1'),
            addressLine2: optional(data, 'addressLine2'),
            landmark: optional(data, 'landmark'),
            locality: optional(data, 'locality'),
            city: text(data, 'city'),
            state: text(data, 'state'),
            pinCode: text(data, 'pinCode'),
            latitude: text(data, 'latitude'),
            longitude: text(data, 'longitude'),
            accessInstructions: optional(data, 'accessInstructions'),
          }),
        )
      }
    >
      {(errors, changed) => (
        <>
          <p className="notice">
            Drivers see only the area and an approximate position. The exact address is shared after a booking is
            confirmed.
          </p>
          {line('addressLine1', 'House or building, street', address?.addressLine1, 200, errors.addressLine1)}
          {line('addressLine2', 'Floor, flat or unit (optional)', address?.addressLine2, 200, errors.addressLine2)}
          <div className={styles.pair}>
            {line('locality', 'Area (optional)', address?.locality, 120, errors.locality, 'Shown to drivers')}
            {line('landmark', 'Landmark (optional)', address?.landmark, 120, errors.landmark)}
            {line('city', 'City', address?.city, 100, errors.city)}
            {line('state', 'State', address?.state, 100, errors.state)}
            {line('pinCode', 'PIN code', address?.pinCode, 6, errors.pinCode)}
          </div>
          <div ref={fields} className={styles.section}>
            <h3>Mark the charger on the map</h3>
            <p>Zoom in and tap the exact spot, or drag the pin. If you are at the charger, use your location.</p>
            <div>
              <button type="button" className="button button-outline" aria-disabled={locating} onClick={() => locate(changed)}>
                {locating ? 'Finding you…' : 'Use my current location'}
              </button>
            </div>
            {problem && (
              <p role="alert" className="alert">
                {problem}
              </p>
            )}
            <Suspense fallback={<p role="status">Loading the map…</p>}>
              <LocationMap
                position={valid ? [Number(latitude), Number(longitude)] : null}
                onPick={(lat, lng) => pick(lat, lng, changed)}
              />
            </Suspense>
            <div className={styles.pair}>
              <Field label="Latitude" error={errors.latitude}>
                {(control) => (
                  <input
                    {...control}
                    name="latitude"
                    maxLength={11}
                    value={latitude}
                    onChange={(event) => setLatitude(event.target.value)}
                  />
                )}
              </Field>
              <Field label="Longitude" error={errors.longitude}>
                {(control) => (
                  <input
                    {...control}
                    name="longitude"
                    maxLength={11}
                    value={longitude}
                    onChange={(event) => setLongitude(event.target.value)}
                  />
                )}
              </Field>
            </div>
          </div>
          <Field
            label="How to get in (optional)"
            hint="Gate codes, where to ring, who to ask. Shared only after a booking is confirmed."
            error={errors.accessInstructions}
          >
            {(control) => (
              <textarea
                {...control}
                name="accessInstructions"
                rows={3}
                maxLength={1000}
                defaultValue={listing.accessInstructions ?? ''}
              />
            )}
          </Field>
        </>
      )}
    </Form>
  );
}

export function SpecificationsStep({ listing, submitLabel, onSaved }: ListingStepProps) {
  const { data: connectors, error, reload } = useApiData(listConnectorTypes);
  const [type, setType] = useState<ChargerType | undefined>(listing.chargerType);

  if (error !== null) return <LoadError message={errorMessage(error)} onRetry={reload} />;
  if (!connectors) return <p role="status">Loading connector types…</p>;
  return (
    <Form
      submitLabel={submitLabel}
      pendingLabel="Saving…"
      validate={validateSpecifications}
      onSubmit={async (data) =>
        onSaved(
          await saveListing(listing.id, {
            chargerType: text(data, 'chargerType') as ChargerType,
            connectorTypes: data.getAll('connectorTypes').map(String),
            powerKw: text(data, 'powerKw'),
            numberOfConnectors: Number(text(data, 'numberOfConnectors')),
            tetheredCable: data.has('tetheredCable'),
            manufacturer: optional(data, 'manufacturer'),
            model: optional(data, 'model'),
          }),
        )
      }
    >
      {(errors) => (
        <>
          <Choices
            type="radio"
            legend="Charger type"
            name="chargerType"
            options={[
              { value: 'AC', label: 'AC', hint: 'Most home and office chargers' },
              { value: 'DC', label: 'DC', hint: 'Fast charging' },
            ]}
            selected={[type ?? '']}
            error={errors.chargerType}
            onChange={(value) => setType(value as ChargerType)}
          />
          {type && (
            <Choices
              key={type}
              type="checkbox"
              legend="Connectors"
              name="connectorTypes"
              options={connectors
                .filter(({ currentType }) => currentType === 'AC_DC' || currentType === type)
                .map(({ code, name }) => ({ value: code, label: shortName(name) }))}
              selected={listing.connectorTypes}
              error={errors.connectorTypes}
            />
          )}
          <div className={styles.pair}>
            <Field
              label="Power in kW"
              hint={type && `${POWER_RANGE[type][0]} to ${POWER_RANGE[type][1]} kW`}
              error={errors.powerKw}
            >
              {(control) => (
                <input
                  {...control}
                  name="powerKw"
                  inputMode="decimal"
                  maxLength={5}
                  defaultValue={listing.powerKw ?? ''}
                />
              )}
            </Field>
            <Field label="Number of connectors" error={errors.numberOfConnectors}>
              {(control) => (
                <input
                  {...control}
                  name="numberOfConnectors"
                  inputMode="numeric"
                  maxLength={2}
                  defaultValue={listing.numberOfConnectors}
                />
              )}
            </Field>
            <Field label="Make (optional)" error={errors.manufacturer}>
              {(control) => (
                <input {...control} name="manufacturer" maxLength={80} defaultValue={listing.manufacturer ?? ''} />
              )}
            </Field>
            <Field label="Model (optional)" error={errors.model}>
              {(control) => <input {...control} name="model" maxLength={80} defaultValue={listing.model ?? ''} />}
            </Field>
          </div>
          <label className={styles.check}>
            <input type="checkbox" name="tetheredCable" defaultChecked={listing.tetheredCable} />
            <span>The cable is attached to the charger, so drivers don’t need their own</span>
          </label>
        </>
      )}
    </Form>
  );
}

export function AmenitiesStep({ listing, submitLabel, onSaved }: ListingStepProps) {
  const { data: amenities, error, reload } = useApiData(listAmenities);

  if (error !== null) return <LoadError message={errorMessage(error)} onRetry={reload} />;
  if (!amenities) return <p role="status">Loading amenities…</p>;
  return (
    <Form
      submitLabel={submitLabel}
      pendingLabel="Saving…"
      validate={validateAmenities}
      onSubmit={async (data) =>
        onSaved(
          await saveListing(listing.id, {
            parkingType: text(data, 'parkingType'),
            parkingDetails: optional(data, 'parkingDetails'),
            amenities: data.getAll('amenities').map(String),
            houseRules: optional(data, 'houseRules'),
          }),
        )
      }
    >
      {(errors) => (
        <>
          <Choices
            type="radio"
            legend="Where do drivers park?"
            name="parkingType"
            options={options(PARKING_TYPES)}
            selected={[listing.parkingType ?? '']}
            error={errors.parkingType}
          />
          <Field
            label="Parking notes (optional)"
            hint="Shown to drivers, for example: fits cars up to 4.5 m."
            error={errors.parkingDetails}
          >
            {(control) => (
              <textarea
                {...control}
                name="parkingDetails"
                rows={2}
                maxLength={500}
                defaultValue={listing.parkingDetails ?? ''}
              />
            )}
          </Field>
          <Choices
            type="checkbox"
            legend="Amenities (optional)"
            name="amenities"
            options={amenities.map(({ code, name }) => ({ value: code, label: name }))}
            selected={listing.amenities.map(({ code }) => code)}
            error={errors.amenities}
          />
          <Field label="House rules (optional)" error={errors.houseRules}>
            {(control) => (
              <textarea
                {...control}
                name="houseRules"
                rows={3}
                maxLength={1000}
                defaultValue={listing.houseRules ?? ''}
              />
            )}
          </Field>
        </>
      )}
    </Form>
  );
}

export function PriceStep({ listing, submitLabel, onSaved }: ListingStepProps) {
  return (
    <Form
      submitLabel={submitLabel}
      pendingLabel="Saving…"
      validate={validatePrice}
      onSubmit={async (data) =>
        onSaved(
          await saveListing(listing.id, {
            pricing: {
              hourlyRate: text(data, 'pricing.hourlyRate'),
              minimumPrice: optional(data, 'pricing.minimumPrice'),
            },
          }),
        )
      }
    >
      {(errors) => (
        <>
          <p>
            Drivers pay for the time they book, not per unit of electricity. A new price applies to new bookings only.
          </p>
          <div className={styles.pair}>
            <Field label="Price per hour (₹)" error={errors['pricing.hourlyRate']}>
              {(control) => (
                <input
                  {...control}
                  name="pricing.hourlyRate"
                  inputMode="decimal"
                  maxLength={9}
                  defaultValue={listing.pricing?.hourlyRate ?? ''}
                />
              )}
            </Field>
            <Field
              label="Minimum per booking (₹, optional)"
              hint="Charged when a short booking would cost less."
              error={errors['pricing.minimumPrice']}
            >
              {(control) => (
                <input
                  {...control}
                  name="pricing.minimumPrice"
                  inputMode="decimal"
                  maxLength={9}
                  defaultValue={listing.pricing?.minimumPrice ?? ''}
                />
              )}
            </Field>
          </div>
        </>
      )}
    </Form>
  );
}
