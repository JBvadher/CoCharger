import Choices from '../../components/Choices';
import Field from '../../components/Field';
import Form, { text, type FieldErrors } from '../../components/Form';
import shared from '../../components/Page.module.css';
import { decimalError } from '../../lib/decimalError';
import type { ConnectorType } from '../search/api';
import { saveVehicle, type Vehicle, type VehicleInput } from './api';

interface Props {
  /** The vehicle to change, or null for a new one. */
  vehicle: Vehicle | null;
  connectorTypes: ConnectorType[];
  onSaved: () => void;
  onCancel: () => void;
}

const number = (data: FormData, name: string) => (text(data, name) ? Number(text(data, name)) : undefined);

function readForm(data: FormData, vehicle: Vehicle | null): VehicleInput {
  return {
    manufacturer: text(data, 'manufacturer'),
    model: text(data, 'model'),
    variant: text(data, 'variant') || undefined,
    nickname: text(data, 'nickname') || undefined,
    modelYear: number(data, 'modelYear'),
    registrationNumber: text(data, 'registrationNumber') || undefined,
    connectorTypes: data.getAll('connectorTypes').map(String),
    batteryCapacityKwh: number(data, 'batteryCapacityKwh'),
    acChargingKw: number(data, 'acChargingKw'),
    dcChargingKw: number(data, 'dcChargingKw'),
    imageKey: vehicle?.imageKey, // not shown here, and must not be cleared
  };
}

/** The backend checks all of this again, and also whether the connectors fit the charging powers. */
function validate(data: FormData): FieldErrors {
  const year = text(data, 'modelYear');
  return {
    manufacturer: text(data, 'manufacturer') ? undefined : 'Enter the make, such as Tata.',
    model: text(data, 'model') ? undefined : 'Enter the model, such as Nexon EV.',
    modelYear: year && !/^(199\d|20\d\d)$/.test(year) ? 'Enter a year such as 2024, or leave this empty.' : undefined,
    connectorTypes: data.has('connectorTypes') ? undefined : 'Choose at least one connector.',
    batteryCapacityKwh: decimalError(text(data, 'batteryCapacityKwh'), 2, 1, 300, 'Enter 1 to 300 kWh, such as 40.5.'),
    acChargingKw: decimalError(text(data, 'acChargingKw'), 2, 1, 50, 'Enter 1 to 50 kW, such as 7.2.'),
    dcChargingKw: text(data, 'dcChargingKw')
      ? decimalError(text(data, 'dcChargingKw'), 2, 1, 500, 'Enter 1 to 500 kW, or leave this empty.')
      : undefined,
  };
}

export default function VehicleForm({ vehicle, connectorTypes, onSaved, onCancel }: Props) {
  return (
    <section className={`${shared.section} ${shared.content}`} aria-labelledby="vehicle-form">
      <h2 id="vehicle-form">{vehicle ? 'Edit vehicle' : 'Add a vehicle'}</h2>
      <Form
        submitLabel="Save vehicle"
        pendingLabel="Saving…"
        validate={validate}
        onSubmit={async (data) => {
          await saveVehicle(vehicle?.id ?? null, readForm(data, vehicle));
          onSaved();
        }}
        actions={(pending) => (
          <button type="button" className="button button-outline" disabled={pending} onClick={onCancel}>
            Cancel
          </button>
        )}
      >
        {(errors) => (
          <>
            <div className={shared.pair}>
              <Field label="Make" error={errors.manufacturer}>
                {(control) => (
                  <input
                    {...control}
                    name="manufacturer"
                    maxLength={60}
                    defaultValue={vehicle?.manufacturer}
                    autoFocus
                  />
                )}
              </Field>
              <Field label="Model" error={errors.model}>
                {(control) => <input {...control} name="model" maxLength={60} defaultValue={vehicle?.model} />}
              </Field>
              <Field label="Variant (optional)" error={errors.variant}>
                {(control) => <input {...control} name="variant" maxLength={60} defaultValue={vehicle?.variant} />}
              </Field>
              <Field label="Year (optional)" error={errors.modelYear}>
                {(control) => (
                  <input
                    {...control}
                    name="modelYear"
                    inputMode="numeric"
                    maxLength={4}
                    defaultValue={vehicle?.modelYear}
                  />
                )}
              </Field>
              <Field label="Your name for it (optional)" error={errors.nickname}>
                {(control) => <input {...control} name="nickname" maxLength={60} defaultValue={vehicle?.nickname} />}
              </Field>
              <Field
                label="Number plate (optional)"
                hint="A host sees it only for a confirmed booking."
                error={errors.registrationNumber}
              >
                {(control) => (
                  <input
                    {...control}
                    name="registrationNumber"
                    maxLength={20}
                    autoCapitalize="characters"
                    defaultValue={vehicle?.registrationNumber}
                  />
                )}
              </Field>
            </div>
            <Choices
              type="checkbox"
              legend="Connectors your vehicle can use"
              hint="Include the domestic socket only if you carry a portable charging cable."
              name="connectorTypes"
              options={connectorTypes.map(({ code, name }) => ({ value: code, label: name }))}
              selected={vehicle?.connectorTypes ?? []}
              error={errors.connectorTypes}
            />
            <div className={shared.pair}>
              <Field label="Battery size (kWh)" error={errors.batteryCapacityKwh}>
                {(control) => (
                  <input
                    {...control}
                    name="batteryCapacityKwh"
                    inputMode="decimal"
                    defaultValue={vehicle?.batteryCapacityKwh}
                  />
                )}
              </Field>
              <Field label="Maximum AC charging (kW)" error={errors.acChargingKw}>
                {(control) => (
                  <input {...control} name="acChargingKw" inputMode="decimal" defaultValue={vehicle?.acChargingKw} />
                )}
              </Field>
              <Field label="Maximum DC charging (kW, optional)" error={errors.dcChargingKw}>
                {(control) => (
                  <input {...control} name="dcChargingKw" inputMode="decimal" defaultValue={vehicle?.dcChargingKw} />
                )}
              </Field>
            </div>
          </>
        )}
      </Form>
    </section>
  );
}
