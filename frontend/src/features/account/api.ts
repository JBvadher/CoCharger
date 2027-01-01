import { apiGet, apiSend } from '../../api/client';

export interface Profile {
  userId: number;
  email: string;
  fullName: string;
  phone: string | null;
  phoneVerified: boolean;
  city: string | null;
}

export type AddressType = 'HOME' | 'BILLING';

export interface AddressInput {
  type: AddressType;
  label: string | null;
  line1: string;
  line2: string | null;
  landmark: string | null;
  locality: string | null;
  city: string;
  stateRegion: string | null;
  postalCode: string;
  countryCode: string;
  latitude: number | null;
  longitude: number | null;
}

export interface Address extends AddressInput {
  id: number;
}

export const getProfile = () => apiGet<Profile>('/profile');

export const updateProfile = (fullName: string, city: string | null) =>
  apiSend<Profile>('PUT', '/profile', { fullName, city });

export const updatePhone = (phone: string) => apiSend<Profile>('PUT', '/profile/phone', { phone });

export const getAddresses = () => apiGet<Address[]>('/addresses');

export const saveAddress = (id: number | null, input: AddressInput) =>
  id === null ? apiSend<Address>('POST', '/addresses', input) : apiSend<Address>('PUT', `/addresses/${id}`, input);

export const deleteAddress = (id: number) => apiSend<void>('DELETE', `/addresses/${id}`);
