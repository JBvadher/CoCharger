import { apiGet, apiSend } from '../../api/client';

/** Saving replaces the whole vehicle; fields left out are cleared. */
export interface VehicleInput {
  manufacturer: string;
  model: string;
  variant?: string;
  nickname?: string;
  modelYear?: number;
  registrationNumber?: string;
  connectorTypes: string[];
  batteryCapacityKwh?: number;
  acChargingKw?: number;
  dcChargingKw?: number;
  imageKey?: string;
}

export interface Vehicle extends VehicleInput {
  id: number;
  /** Charger connectors it can use, worked out by the backend (a CCS2 inlet also takes Type 2). */
  compatibleConnectorTypes: string[];
  isDefault: boolean;
}

export const getVehicles = () => apiGet<Vehicle[]>('/vehicles');

export const saveVehicle = (id: number | null, input: VehicleInput) =>
  id === null ? apiSend<Vehicle>('POST', '/vehicles', input) : apiSend<Vehicle>('PUT', `/vehicles/${id}`, input);

export const setDefaultVehicle = (id: number) => apiSend<Vehicle>('POST', `/vehicles/${id}/set-default`);

export const deleteVehicle = (id: number) => apiSend<void>('DELETE', `/vehicles/${id}`);

export const vehicleName = ({ manufacturer, model, nickname }: VehicleInput) =>
  nickname ? `${nickname} (${manufacturer} ${model})` : `${manufacturer} ${model}`;
