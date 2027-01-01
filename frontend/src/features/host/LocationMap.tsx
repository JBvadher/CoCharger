import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { useEffect, useRef, useState } from 'react';
import { addTiles, INDIA } from '../../lib/mapTiles';
import styles from './LocationMap.module.css';

interface Props {
  position: [number, number] | null;
  onPick: (latitude: number, longitude: number) => void;
}

/** Sets the exact position by tapping the map or dragging the pin. The number fields do the same from the keyboard. */
export default function LocationMap({ position, onPick }: Props) {
  const container = useRef<HTMLDivElement>(null);
  const mapRef = useRef<L.Map>(null);
  const pin = useRef<L.Marker>(null);
  const pick = useRef(onPick);
  const [tilesFailed, setTilesFailed] = useState(false);
  const latitude = position?.[0];
  const longitude = position?.[1];

  useEffect(() => {
    pick.current = onPick;
  });

  useEffect(() => {
    const map = L.map(container.current!, { maxZoom: 19, minZoom: 4, scrollWheelZoom: false }).fitBounds(INDIA);
    mapRef.current = map;
    addTiles(map, setTilesFailed);
    map.on('click', ({ latlng }) => pick.current(latlng.lat, latlng.lng));
    return () => {
      pin.current = null;
      map.remove();
    };
  }, []);

  useEffect(() => {
    const map = mapRef.current!;
    if (latitude === undefined || longitude === undefined) {
      pin.current?.remove();
      pin.current = null;
      return;
    }
    if (pin.current) {
      pin.current.setLatLng([latitude, longitude]);
    } else {
      const icon = L.divIcon({ className: styles.pin, iconSize: [28, 28], iconAnchor: [14, 33] });
      const marker = L.marker([latitude, longitude], { icon, draggable: true, keyboard: false }).addTo(map);
      marker.on('dragend', () => pick.current(marker.getLatLng().lat, marker.getLatLng().lng));
      pin.current = marker;
      map.setView([latitude, longitude], Math.max(map.getZoom(), 16), { animate: false });
    }
    if (!map.getBounds().contains([latitude, longitude])) map.setView([latitude, longitude], 16, { animate: false });
  }, [latitude, longitude]);

  return (
    <div>
      <div ref={container} className={styles.map} role="region" aria-label="Map to mark the charger" />
      {tilesFailed && (
        <p role="status" className={styles.note}>
          The map background could not be loaded. Use your current location or enter the coordinates below.
        </p>
      )}
    </div>
  );
}
