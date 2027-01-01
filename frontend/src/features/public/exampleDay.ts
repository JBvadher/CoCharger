/** The illustration on the landing page, labelled there as an example. Real chargers come from the API. */
interface ExampleCharger {
  area: string;
  city: string;
  spec: string;
  hourlyRate: number;
  /** Free windows in the example day, as [start, end] hours. */
  free: [number, number][];
}

export const EXAMPLE_DAY: ExampleCharger[] = [
  { area: 'Indiranagar', city: 'Bengaluru', spec: 'Type 2, 7.4 kW', hourlyRate: 80, free: [[6, 9], [13, 18], [20, 24]] },
  { area: 'Koregaon Park', city: 'Pune', spec: 'CCS2, 30 kW', hourlyRate: 320, free: [[8, 11], [12, 14], [16, 21]] },
  { area: 'Powai', city: 'Mumbai', spec: 'Type 2, 11 kW', hourlyRate: 110, free: [[10, 17], [21, 24]] },
  { area: 'Whitefield', city: 'Bengaluru', spec: 'Type 2, 11 kW', hourlyRate: 105, free: [[6, 8], [18, 24]] },
];
