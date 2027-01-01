import Field from '../../components/Field';
import Form, { text } from '../../components/Form';
import { saveAddress, type Address, type AddressInput, type AddressType } from './api';
import styles from './account.module.css';
import { validateAddress } from './validation';

interface Props {
  /** The address to change, or null for a new one. */
  address: Address | null;
  onSaved: (saved: Address) => void;
  /** Left out when there is nothing to go back to. */
  onCancel?: () => void;
}

const PLACE_FIELDS = ['line1', 'line2', 'locality', 'city', 'stateRegion', 'postalCode'] as const;

/** Saving replaces the whole address, so values this form doesn't show are carried over. */
function readForm(data: FormData, address: Address | null): AddressInput {
  const input: AddressInput = {
    type: text(data, 'type') as AddressType,
    label: text(data, 'label') || null,
    line1: text(data, 'line1'),
    line2: text(data, 'line2') || null,
    landmark: text(data, 'landmark') || null,
    locality: text(data, 'locality') || null,
    city: text(data, 'city'),
    stateRegion: text(data, 'stateRegion') || null,
    postalCode: text(data, 'postalCode'),
    countryCode: address?.countryCode ?? 'IN',
    latitude: null,
    longitude: null,
  };
  // Stored coordinates are only right while the place stays the same.
  if (address && PLACE_FIELDS.every((name) => input[name] === address[name])) {
    input.latitude = address.latitude;
    input.longitude = address.longitude;
  }
  return input;
}

export default function AddressForm({ address, onSaved, onCancel }: Props) {
  return (
    <section className={styles.section} aria-labelledby="address-form">
      <h2 id="address-form">{address ? 'Edit address' : 'Add an address'}</h2>
      <Form
        submitLabel="Save address"
        pendingLabel="Saving…"
        validate={(data) => validateAddress(readForm(data, address))}
        onSubmit={async (data) => onSaved(await saveAddress(address?.id ?? null, readForm(data, address)))}
        actions={(pending) =>
          onCancel && (
            <button type="button" className="button button-outline" disabled={pending} onClick={onCancel}>
              Cancel
            </button>
          )
        }
      >
        {(errors) => (
          <>
            <Field label="Type" error={errors.type}>
              {(control) => (
                <select {...control} name="type" defaultValue={address?.type ?? 'HOME'} autoFocus>
                  <option value="HOME">Home</option>
                  <option value="BILLING">Billing</option>
                </select>
              )}
            </Field>
            <Field label="Name for this address (optional)" error={errors.label}>
              {(control) => <input {...control} name="label" maxLength={60} defaultValue={address?.label ?? ''} />}
            </Field>
            <Field label="House or building, street" error={errors.line1}>
              {(control) => (
                <input
                  {...control}
                  name="line1"
                  autoComplete="address-line1"
                  maxLength={200}
                  defaultValue={address?.line1}
                />
              )}
            </Field>
            <Field label="Floor, flat or unit (optional)" error={errors.line2}>
              {(control) => (
                <input
                  {...control}
                  name="line2"
                  autoComplete="address-line2"
                  maxLength={200}
                  defaultValue={address?.line2 ?? ''}
                />
              )}
            </Field>
            <div className={styles.pair}>
              <Field label="Area (optional)" error={errors.locality}>
                {(control) => (
                  <input {...control} name="locality" maxLength={120} defaultValue={address?.locality ?? ''} />
                )}
              </Field>
              <Field label="Landmark (optional)" error={errors.landmark}>
                {(control) => (
                  <input {...control} name="landmark" maxLength={120} defaultValue={address?.landmark ?? ''} />
                )}
              </Field>
              <Field label="City" error={errors.city}>
                {(control) => (
                  <input
                    {...control}
                    name="city"
                    autoComplete="address-level2"
                    maxLength={100}
                    defaultValue={address?.city}
                  />
                )}
              </Field>
              <Field label="State (optional)" error={errors.stateRegion}>
                {(control) => (
                  <input
                    {...control}
                    name="stateRegion"
                    autoComplete="address-level1"
                    maxLength={100}
                    defaultValue={address?.stateRegion ?? ''}
                  />
                )}
              </Field>
              <Field
                label={address && address.countryCode !== 'IN' ? 'Postal code' : 'PIN code'}
                error={errors.postalCode}
              >
                {(control) => (
                  <input
                    {...control}
                    name="postalCode"
                    autoComplete="postal-code"
                    maxLength={20}
                    defaultValue={address?.postalCode}
                  />
                )}
              </Field>
            </div>
          </>
        )}
      </Form>
    </section>
  );
}
