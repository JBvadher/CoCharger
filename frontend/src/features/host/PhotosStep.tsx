import { useRef, useState, type ChangeEvent } from 'react';
import { errorMessage } from '../../api/errorMessage';
import { ApiError } from '../../api/errors';
import { addPhoto, deletePhoto, setCoverPhoto, type Listing } from './api';
import shared from '../../components/Page.module.css';
import HostPhoto from './HostPhoto';
import styles from './PhotosStep.module.css';
import { preparePhoto } from './preparePhoto';
import { MAX_FILE_BYTES } from './validation';

const MAX_PHOTOS = 10; // the backend's limit

/** The reason the server gives for one file, for example that it is too small. */
const photoError = (error: unknown) =>
  (error instanceof ApiError && error.fieldErrors[0]?.message) || errorMessage(error);

interface Props {
  listing: Listing;
  onChange: (changed: Listing) => void;
}

export default function PhotosStep({ listing, onChange }: Props) {
  const [progress, setProgress] = useState<{ current: number; total: number } | null>(null);
  const [busy, setBusy] = useState(false);
  const [confirmingId, setConfirmingId] = useState<number | null>(null);
  const [failures, setFailures] = useState<string[]>([]);
  const [message, setMessage] = useState('');
  const headingRef = useRef<HTMLHeadingElement>(null);
  const { id, photos } = listing;
  const working = busy || progress !== null;

  async function handleFiles(event: ChangeEvent<HTMLInputElement>) {
    const input = event.currentTarget;
    const files = [...(input.files ?? [])];
    input.value = ''; // so that the same file can be chosen again
    const chosen = files.slice(0, MAX_PHOTOS - photos.length);
    const failed =
      files.length > chosen.length ? [`Only ${chosen.length} more fit: a listing can have ${MAX_PHOTOS} photos.`] : [];
    let added = 0;
    setMessage('');
    setFailures([]);
    for (const [index, file] of chosen.entries()) {
      setProgress({ current: index + 1, total: chosen.length });
      try {
        const photo = await preparePhoto(file);
        if (photo.size > MAX_FILE_BYTES) throw new Error('too large');
        onChange(await addPhoto(id, photo));
        added++;
      } catch (error) {
        failed.push(`${file.name}: ${error instanceof ApiError ? photoError(error) : 'This photo is larger than 5 MB.'}`);
      }
    }
    setProgress(null);
    setFailures(failed);
    if (added > 0) setMessage(added === 1 ? 'Photo added.' : `${added} photos added.`);
  }

  async function change(call: () => Promise<Listing>, done: string) {
    if (working) return;
    setBusy(true);
    setFailures([]);
    setMessage('');
    try {
      onChange(await call());
      setConfirmingId(null);
      setMessage(done);
      headingRef.current?.focus(); // the button that was used is gone
    } catch (error) {
      setFailures([photoError(error)]);
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <p>Add at least one photo of the charger and its parking spot. The cover photo is the one drivers see first.</p>
      <h3 ref={headingRef} tabIndex={-1} className={styles.count}>
        {photos.length} of {MAX_PHOTOS} photos
      </h3>
      {photos.length > 0 && (
        <ul className={styles.photos}>
          {photos.map((photo, index) => (
            <li key={photo.id}>
              <HostPhoto listingId={id} photoId={photo.id} alt={`Photo ${index + 1}`} />
              {confirmingId === photo.id ? (
                <div key="confirm" className={shared.actions}>
                  <button
                    type="button"
                    className="button"
                    aria-disabled={working}
                    onClick={() => void change(() => deletePhoto(id, photo.id), 'Photo deleted.')}
                  >
                    {busy ? 'Deleting…' : 'Yes, delete'}
                  </button>
                  <button type="button" className="button button-outline" onClick={() => setConfirmingId(null)} autoFocus>
                    Keep it
                  </button>
                </div>
              ) : (
                <div key="actions" className={shared.actions}>
                  {photo.cover ? (
                    <strong>Cover photo</strong>
                  ) : (
                    <button
                      type="button"
                      className="button button-outline"
                      aria-label={`Use photo ${index + 1} as cover`}
                      aria-disabled={working}
                      onClick={() => void change(() => setCoverPhoto(id, photo.id), 'Cover photo changed.')}
                    >
                      Use as cover
                    </button>
                  )}
                  <button
                    type="button"
                    className="button button-outline"
                    aria-label={`Delete photo ${index + 1}`}
                    onClick={() => setConfirmingId(photo.id)}
                  >
                    Delete
                  </button>
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
      {failures.length > 0 && (
        <div role="alert" className="alert">
          {failures.map((failure) => (
            <p key={failure}>{failure}</p>
          ))}
        </div>
      )}
      <p role="status" className={shared.saved}>
        {progress ? `Uploading ${progress.current} of ${progress.total}…` : message}
      </p>
      {progress && <progress value={progress.current - 1} max={progress.total} aria-label="Upload" />}
      {photos.length < MAX_PHOTOS && (
        <label className={`button button-outline ${styles.add}`}>
          Add photos
          <input
            type="file"
            accept="image/jpeg,image/png"
            multiple
            className="visually-hidden"
            disabled={working}
            onChange={(event) => void handleFiles(event)}
          />
        </label>
      )}
      <p className="muted">JPEG or PNG, at least 400 × 300 pixels. Don’t show house numbers or number plates.</p>
    </>
  );
}
