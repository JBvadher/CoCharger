const MAX_EDGE_PX = 1920; // the size the backend stores

/**
 * Turns a photo the right way up and scales it down before the upload. Phone photos are often stored
 * sideways with a note on how to turn them, which the backend drops, and are often larger than 5 MB.
 * A file this browser cannot draw is sent as it is; the backend then says what is wrong with it.
 */
export async function preparePhoto(file: File): Promise<Blob> {
  try {
    const image = await createImageBitmap(file, { imageOrientation: 'from-image' });
    const scale = Math.min(1, MAX_EDGE_PX / Math.max(image.width, image.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.round(image.width * scale);
    canvas.height = Math.round(image.height * scale);
    const context = canvas.getContext('2d')!;
    context.fillStyle = '#ffffff'; // transparent areas would turn black
    context.fillRect(0, 0, canvas.width, canvas.height);
    context.drawImage(image, 0, 0, canvas.width, canvas.height);
    image.close();
    return await new Promise<Blob>((resolve) => canvas.toBlob((blob) => resolve(blob ?? file), 'image/jpeg', 0.9));
  } catch {
    return file;
  }
}
