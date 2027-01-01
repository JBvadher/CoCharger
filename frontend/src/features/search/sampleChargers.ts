/** Presentation samples only. They are replaced by GET /api/v1/chargers when live search is connected. */
export interface SampleCharger {
  name: string;
  area: string;
  city: string;
  connectorType: string;
  chargerType: 'AC' | 'DC';
  powerKw: string;
  hourlyRate: string;
  /** Free windows in an example day, as [start, end] hours. */
  free: [number, number][];
}

/** Codes and names match GET /api/v1/public/connector-types. */
export const CONNECTOR_NAMES: Record<string, string> = {
  TYPE_2: 'Type 2',
  CCS2: 'CCS2',
  DOMESTIC_SOCKET: 'Domestic socket',
};

export const SAMPLE_CHARGERS: SampleCharger[] = [
  {
    name: 'Driveway wall box',
    area: 'Indiranagar',
    city: 'Bengaluru',
    connectorType: 'TYPE_2',
    chargerType: 'AC',
    powerKw: '7.4',
    hourlyRate: '80.00',
    free: [
      [6, 9],
      [13, 18],
      [20, 24],
    ],
  },
  {
    name: 'Covered car park fast charger',
    area: 'Koregaon Park',
    city: 'Pune',
    connectorType: 'CCS2',
    chargerType: 'DC',
    powerKw: '30',
    hourlyRate: '320.00',
    free: [
      [8, 11],
      [12, 14],
      [16, 21],
    ],
  },
  {
    name: 'Apartment visitor bay',
    area: 'Powai',
    city: 'Mumbai',
    connectorType: 'TYPE_2',
    chargerType: 'AC',
    powerKw: '11',
    hourlyRate: '110.00',
    free: [
      [10, 17],
      [21, 24],
    ],
  },
  {
    name: 'Garage wall box',
    area: 'Whitefield',
    city: 'Bengaluru',
    connectorType: 'TYPE_2',
    chargerType: 'AC',
    powerKw: '11',
    hourlyRate: '105.00',
    free: [
      [6, 8],
      [18, 24],
    ],
  },
  {
    name: 'Home 15 A socket',
    area: 'Gachibowli',
    city: 'Hyderabad',
    connectorType: 'DOMESTIC_SOCKET',
    chargerType: 'AC',
    powerKw: '3.3',
    hourlyRate: '45.00',
    free: [[9, 19]],
  },
  {
    name: 'Office forecourt fast charger',
    area: 'Bodakdev',
    city: 'Ahmedabad',
    connectorType: 'CCS2',
    chargerType: 'DC',
    powerKw: '25',
    hourlyRate: '280.00',
    free: [
      [7, 10],
      [14, 22],
    ],
  },
];

export interface ChargerFilters {
  place: string;
  connectorType: string;
  chargerType: string;
}

export function filterSampleChargers({ place, connectorType, chargerType }: ChargerFilters): SampleCharger[] {
  const wanted = place.trim().toLowerCase();
  return SAMPLE_CHARGERS.filter(
    (charger) =>
      `${charger.area}, ${charger.city}`.toLowerCase().includes(wanted) &&
      (!connectorType || charger.connectorType === connectorType) &&
      (!chargerType || charger.chargerType === chargerType),
  );
}
