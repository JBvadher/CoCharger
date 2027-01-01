/**
 * The search lives in the page address, so it survives reloads, Back and sharing. Filters have the
 * names of the API parameters and are checked by the API. Only the page uses: `place`, `origin` (what
 * the coordinates mean), `view` and `charger` (the open preview); its `page` starts at 1.
 */
export const FILTERS = [
  'availableDate',
  'availableTime',
  'durationMinutes',
  'chargerType',
  'connectorType',
  'minPowerKw',
  'maxPowerKw',
  'minPrice',
  'maxPrice',
  'minRating',
  'amenity',
] as const;

const PAGE_SIZE = 12;
export const DEFAULT_RADIUS_KM = 10;
/** The platform allows 1 to 50 km. */
export const RADIUS_OPTIONS = [1, 2, 5, 10, 25, 50];

export type Changes = Record<string, string | string[] | null>;

/** A copy with the changes applied. Any change of the search itself starts again at page 1. */
export function withChanges(params: URLSearchParams, changes: Changes): URLSearchParams {
  const next = new URLSearchParams(params);
  if (Object.keys(changes).some((name) => name !== 'view' && name !== 'charger')) next.delete('page');
  for (const [name, value] of Object.entries(changes)) {
    next.delete(name);
    for (const item of Array.isArray(value) ? value : [value]) {
      if (item) next.append(name, item);
    }
  }
  return next;
}

export interface Centre {
  latitude: number;
  longitude: number;
  radiusKm: number;
}

export function centreOf(params: URLSearchParams): Centre | null {
  if (!params.get('latitude') || !params.get('longitude')) return null;
  const latitude = Number(params.get('latitude'));
  const longitude = Number(params.get('longitude'));
  const radiusKm = Number(params.get('radiusKm')) || DEFAULT_RADIUS_KM;
  return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180 ? { latitude, longitude, radiusKm } : null;
}

/** Parameters for searching around a point, rounded to about 100 m: nobody's exact position goes in a link. */
export function around(latitude: number, longitude: number, radiusKm: number): Changes {
  return {
    latitude: latitude.toFixed(3),
    longitude: longitude.toFixed(3),
    radiusKm: String(radiusKm),
  };
}

/** The ways to read the typed place, most likely first. With coordinates the place is only a label. */
export function placeQueries(params: URLSearchParams): Record<string, string>[] {
  const place = params.get('place') ?? '';
  const pinCode = /\b[1-9]\d{5}\b/.exec(place)?.[0];
  const [first, second] = place.split(',').map((part) => part.trim()).filter(Boolean);
  if (params.has('latitude') || !first) return [{}];
  if (pinCode) return [{ pinCode }];
  if (second) return [{ area: first, city: second }, { city: first }, { area: first }];
  return [{ city: first }, { area: first }];
}

export function toApiQuery(params: URLSearchParams, place: Record<string, string>): URLSearchParams {
  const query = new URLSearchParams(place);
  for (const name of [...FILTERS, 'latitude', 'longitude', 'radiusKm', 'sort']) {
    for (const value of params.getAll(name)) query.append(name, value);
  }
  const page = Number(params.get('page'));
  query.set('page', String(Number.isInteger(page) && page > 1 ? page - 1 : 0));
  query.set('size', String(PAGE_SIZE));
  return query;
}
