import type { ChargerSummary } from './api';

export function ratingLabel({ averageRating, reviewCount }: Pick<ChargerSummary, 'averageRating' | 'reviewCount'>) {
  if (averageRating === undefined) return 'No reviews yet';
  return `★ ${averageRating.toFixed(1)} (${reviewCount} ${reviewCount === 1 ? 'review' : 'reviews'})`;
}

/** "Type 2 (Mennekes)" → "Type 2" */
export const shortName = (name: string) => name.replace(/ \(.*\)$/, '');

export function formatDuration(minutes: number): string {
  const hours = minutes / 60;
  return minutes < 60 ? `${minutes} minutes` : `${hours} ${hours === 1 ? 'hour' : 'hours'}`;
}
