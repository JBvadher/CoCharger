import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import { useEffect, useRef, useState } from 'react';
import { formatMoney } from '../../lib/formatMoney';
import type { ChargerSummary } from './api';
import styles from './ChargerMap.module.css';
import { RADIUS_OPTIONS, type Centre } from './searchParams';

const TILE_URL = import.meta.env.VITE_MAP_TILE_URL || 'https://tile.openstreetmap.org/{z}/{x}/{y}.png';
const ATTRIBUTION =
  import.meta.env.VITE_MAP_ATTRIBUTION ||
  '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors';
const INDIA = L.latLngBounds([8, 68.5], [35.5, 97.5]);
const GREEN = '#0b4f3a';

interface Props {
  chargers: ChargerSummary[];
  centre: Centre | null;
  /** What the centre is: the visitor, or a map area they chose (the map then stays where it is). */
  origin: string | null;
  highlightedId: number | null;
  onSelect: (id: number) => void;
  onSearchArea: (latitude: number, longitude: number, radiusKm: number) => void;
}

/** Prices on a map. Every position is approximate, drawn as the area the charger is somewhere in. */
export default function ChargerMap({ chargers, centre, origin, highlightedId, onSelect, onSearchArea }: Props) {
  const container = useRef<HTMLDivElement>(null);
  const mapRef = useRef<L.Map>(null);
  const layer = useRef<L.LayerGroup>(null);
  const markers = useRef(new Map<number, L.Marker>());
  const select = useRef(onSelect);
  const moving = useRef(false); // true while this component, not the visitor, moves the map
  const positioned = useRef(false);
  const [moved, setMoved] = useState(false);
  const [tilesFailed, setTilesFailed] = useState(false);

  useEffect(() => {
    select.current = onSelect;
  });

  useEffect(() => {
    const map = L.map(container.current!, { maxZoom: 16, minZoom: 3 });
    mapRef.current = map;
    layer.current = L.layerGroup().addTo(map);
    L.tileLayer(TILE_URL, { attribution: ATTRIBUTION, referrerPolicy: 'strict-origin-when-cross-origin' })
      .on('tileerror', () => setTilesFailed(true))
      .on('tileload', () => setTilesFailed(false))
      .addTo(map);
    map.on('moveend', () => {
      if (!moving.current) setMoved(true);
    });
    return () => {
      positioned.current = false;
      map.remove();
    };
  }, []);

  useEffect(() => {
    const group = layer.current!;
    group.clearLayers();
    markers.current.clear();
    for (const charger of chargers) {
      const { latitude, longitude, radiusMeters } = charger.approximateLocation;
      const price = document.createElement('span');
      price.textContent = formatMoney(charger.pricing.hourlyRate, charger.pricing.currency);
      L.circle([latitude, longitude], {
        radius: radiusMeters,
        color: GREEN,
        weight: 1,
        fillOpacity: 0.12,
        interactive: false,
      }).addTo(group);
      const marker = L.marker([latitude, longitude], {
        icon: L.divIcon({ className: styles.marker, html: price, iconSize: [72, 30] }),
        riseOnHover: true,
      });
      marker.on('click', () => select.current(charger.id));
      // Leaflet gives markers the button role but does not press them from the keyboard.
      marker.on('keydown', ({ originalEvent: event }: L.LeafletKeyboardEvent) => {
        if (event.key !== 'Enter' && event.key !== ' ') return;
        event.preventDefault();
        select.current(charger.id);
      });
      // Leaflet creates the element only once the map has a position.
      marker.on('add', () =>
        marker.getElement()?.setAttribute('aria-label', `${charger.name}, ${price.textContent} per hour`),
      );
      marker.addTo(group);
      markers.current.set(charger.id, marker);
    }
    if (centre && origin === 'me') {
      L.circleMarker([centre.latitude, centre.longitude], {
        radius: 7,
        color: '#ffffff',
        weight: 3,
        fillColor: '#0b1b2b',
        fillOpacity: 1,
      })
        .bindTooltip('Your location')
        .addTo(group);
    }
  }, [chargers, centre, origin]);

  useEffect(() => {
    setMoved(false);
    if (origin === 'map' && positioned.current) return;
    positioned.current = centre !== null || chargers.length > 0;
    const points = chargers.map(({ approximateLocation: at }) => L.latLng(at.latitude, at.longitude));
    const bounds = centre
      ? L.latLng(centre.latitude, centre.longitude).toBounds(centre.radiusKm * 2000)
      : points.length > 0
        ? L.latLngBounds(points)
        : INDIA;
    moving.current = true;
    mapRef.current!.fitBounds(bounds, { maxZoom: 14, padding: centre ? [0, 0] : [40, 40], animate: false });
    moving.current = false;
  }, [chargers, centre, origin]);

  useEffect(() => {
    const marker = highlightedId === null ? undefined : markers.current.get(highlightedId);
    marker?.setZIndexOffset(1000).getElement()?.classList.add(styles.highlighted!);
    return () => {
      marker?.setZIndexOffset(0).getElement()?.classList.remove(styles.highlighted!);
    };
  }, [highlightedId, chargers]);

  function searchArea() {
    const map = mapRef.current!;
    const middle = map.getCenter().wrap();
    const bounds = map.getBounds();
    const reachKm =
      Math.max(
        map.distance(map.getCenter(), [map.getCenter().lat, bounds.getEast()]),
        map.distance(map.getCenter(), [bounds.getNorth(), map.getCenter().lng]),
      ) / 1000;
    const radiusKm = RADIUS_OPTIONS.find((option) => option >= reachKm) ?? RADIUS_OPTIONS.at(-1)!;
    onSearchArea(middle.lat, middle.lng, radiusKm);
  }

  return (
    <div className={styles.wrap}>
      <div ref={container} className={styles.map} role="region" aria-label="Map of chargers" />
      {moved && (
        <button type="button" className={`button ${styles.search}`} onClick={searchArea}>
          Search this area
        </button>
      )}
      {tilesFailed && (
        <p role="status" className={styles.note}>
          The map background could not be loaded. Prices are still in the right place.
        </p>
      )}
    </div>
  );
}
