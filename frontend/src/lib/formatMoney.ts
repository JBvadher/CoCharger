/** Formats a decimal amount string from the API for display, e.g. "80.00" → "₹80". Never used for arithmetic. */
export function formatMoney(amount: string, currency = 'INR'): string {
  const value = Number(amount);
  return new Intl.NumberFormat('en-IN', {
    style: 'currency',
    currency,
    minimumFractionDigits: Number.isInteger(value) ? 0 : 2,
  }).format(value);
}
