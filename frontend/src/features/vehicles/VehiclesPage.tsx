import { useRef, useState } from 'react';
import { Link, useLocation } from 'react-router';
import { ApiError } from '../../api/errors';
import { errorMessage } from '../../api/errorMessage';
import { useApiData } from '../../api/useApiData';
import LoadError from '../../components/LoadError';
import shared from '../../components/Page.module.css';
import { listConnectorTypes } from '../search/api';
import { shortName } from '../search/labels';
import { deleteVehicle, getVehicles, setDefaultVehicle, vehicleName, type Vehicle } from './api';
import VehicleForm from './VehicleForm';

const MAX_VEHICLES = 10; // the backend's limit

async function load() {
  const [vehicles, connectorTypes] = await Promise.all([getVehicles(), listConnectorTypes()]);
  return { vehicles, connectorTypes };
}

export default function VehiclesPage() {
  const { data, error, reload } = useApiData(load);
  // Set when a booking sent the driver here to add a vehicle.
  const returnTo = (useLocation().state as { returnTo?: string } | null)?.returnTo;
  const [editing, setEditing] = useState<Vehicle | 'new' | null>(null);
  const [confirmingId, setConfirmingId] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState('');
  const [failure, setFailure] = useState('');
  const headingRef = useRef<HTMLHeadingElement>(null);

  function open(target: Vehicle | 'new') {
    setEditing(target);
    setConfirmingId(null);
    setMessage('');
    setFailure('');
  }

  /** The button that was used is gone, so focus goes back to the page heading. */
  function finish(text: string) {
    setEditing(null);
    setConfirmingId(null);
    setFailure('');
    setMessage(text);
    headingRef.current?.focus();
  }

  /** The default can move to another vehicle on any change, so the list is read again. */
  function changed(text: string) {
    reload();
    finish(text);
  }

  async function run(action: () => Promise<unknown>, done: string) {
    if (busy) return;
    setBusy(true);
    setMessage('');
    setFailure('');
    try {
      await action();
      changed(done);
    } catch (reason) {
      setFailure(errorMessage(reason));
    } finally {
      setBusy(false);
    }
  }

  const remove = (id: number) =>
    deleteVehicle(id).catch((reason: unknown) => {
      // Already deleted, for example in another tab.
      if (!(reason instanceof ApiError && reason.status === 404)) throw reason;
    });

  const connectorName = (code: string) =>
    shortName(data?.connectorTypes.find((type) => type.code === code)?.name ?? code);

  return (
    <>
      <title>My vehicles | EVShare</title>
      <div className={shared.head}>
        <h1 ref={headingRef} tabIndex={-1}>
          My vehicles
        </h1>
      </div>
      <p>EVShare uses the connectors to check that a charger fits before you book it.</p>
      <p role="status" className={shared.saved}>
        {message}
      </p>
      {returnTo && !editing && (
        <p>
          <Link to={returnTo}>Back to your booking</Link>
        </p>
      )}
      {error !== null && <LoadError message={errorMessage(error)} onRetry={reload} />}
      {!data && error === null && <p role="status">Loading your vehicles…</p>}

      {data && editing && (
        <VehicleForm
          vehicle={editing === 'new' ? null : editing}
          connectorTypes={data.connectorTypes}
          onSaved={() => changed('Your vehicle has been saved.')}
          onCancel={() => finish('')}
        />
      )}

      {data && !editing && (
        <>
          {data.vehicles.length === 0 && <p>You haven’t added a vehicle yet. You need one to book a charger.</p>}
          {failure && (
            <p role="alert" className="alert">
              {failure}
            </p>
          )}
          <ul className={shared.rows}>
            {data.vehicles.map((vehicle) => {
              const name = vehicleName(vehicle);
              return (
                <li key={vehicle.id}>
                  <div className={shared.rowText}>
                    <h2 className={shared.rowTitle}>{name}</h2>
                    {vehicle.isDefault && <p>Used first when you book</p>}
                    <p className="muted">
                      {[
                        vehicle.variant,
                        vehicle.modelYear,
                        vehicle.registrationNumber,
                        vehicle.connectorTypes.map(connectorName).join(', '),
                        vehicle.batteryCapacityKwh && `${vehicle.batteryCapacityKwh} kWh`,
                        vehicle.acChargingKw && `AC up to ${vehicle.acChargingKw} kW`,
                        vehicle.dcChargingKw && `DC up to ${vehicle.dcChargingKw} kW`,
                      ]
                        .filter(Boolean)
                        .join(' · ')}
                    </p>
                  </div>
                  {confirmingId === vehicle.id ? (
                    // Separate keys: a double press on Delete must not land on "Yes, delete".
                    <div key="confirm" className={shared.actions}>
                      <p>Delete this vehicle?</p>
                      <button
                        type="button"
                        className="button"
                        aria-disabled={busy}
                        onClick={() => void run(() => remove(vehicle.id), 'The vehicle has been deleted.')}
                      >
                        {busy ? 'Deleting…' : 'Yes, delete'}
                      </button>
                      <button
                        type="button"
                        className="button button-outline"
                        disabled={busy}
                        onClick={() => finish('')}
                        autoFocus
                      >
                        Keep it
                      </button>
                    </div>
                  ) : (
                    <div key="actions" className={shared.actions}>
                      {!vehicle.isDefault && (
                        <button
                          type="button"
                          className="button button-outline"
                          aria-label={`Use ${name} first`}
                          aria-disabled={busy}
                          onClick={() => void run(() => setDefaultVehicle(vehicle.id), `${name} is now used first.`)}
                        >
                          Use first
                        </button>
                      )}
                      <button
                        type="button"
                        className="button button-outline"
                        aria-label={`Edit ${name}`}
                        onClick={() => open(vehicle)}
                      >
                        Edit
                      </button>
                      <button
                        type="button"
                        className="button button-outline"
                        aria-label={`Delete ${name}`}
                        onClick={() => {
                          setConfirmingId(vehicle.id);
                          setMessage('');
                          setFailure('');
                        }}
                      >
                        Delete
                      </button>
                    </div>
                  )}
                </li>
              );
            })}
          </ul>
          {data.vehicles.length < MAX_VEHICLES ? (
            <div>
              <button type="button" className="button" onClick={() => open('new')}>
                Add a vehicle
              </button>
            </div>
          ) : (
            <p>You have {MAX_VEHICLES} vehicles, the most an account can hold. Delete one to add another.</p>
          )}
        </>
      )}
    </>
  );
}
