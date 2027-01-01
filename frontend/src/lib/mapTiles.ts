import L from 'leaflet';

const TILE_URL = import.meta.env.VITE_MAP_TILE_URL || 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
const ATTRIBUTION =
  import.meta.env.VITE_MAP_ATTRIBUTION ||
  '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors';

export const INDIA = L.latLngBounds([8, 68.5], [35.5, 97.5]);

/** Adds the map background; `onFailed` hears whether it can currently be loaded. */
export function addTiles(map: L.Map, onFailed: (failed: boolean) => void) {
  L.tileLayer(TILE_URL, { attribution: ATTRIBUTION, referrerPolicy: 'strict-origin-when-cross-origin' })
    .on('tileerror', () => onFailed(true))
    .on('tileload', () => onFailed(false))
    .addTo(map);
}
