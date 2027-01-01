/** `message` unless the text is a number from min to max with at most this many decimals. */
export function decimalError(value: string, decimals: number, min: number, max: number, message: string) {
  const valid = new RegExp(`^-?\\d+(\\.\\d{1,${decimals}})?$`).test(value);
  return valid && Number(value) >= min && Number(value) <= max ? undefined : message;
}
