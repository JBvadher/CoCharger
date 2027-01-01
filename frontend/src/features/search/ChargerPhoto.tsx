import { useState } from 'react';
import { photoUrl } from './api';
import styles from './ChargerPhoto.module.css';

interface Props {
  chargerId: number;
  photoId?: number;
  alt: string;
}

/** A listing photo, or a plain tile when there is none or it cannot be loaded. */
export default function ChargerPhoto({ chargerId, photoId, alt }: Props) {
  const [failedId, setFailedId] = useState<number>();

  if (photoId === undefined || photoId === failedId) {
    return (
      <div className={`${styles.photo} ${styles.none}`}>
        <svg viewBox="0 0 24 24" width="40" height="40" aria-hidden="true">
          <path
            d="M9 3v5M15 3v5M6.5 8h11v3.5a5.5 5.5 0 0 1-11 0zM12 17v4"
            fill="none"
            stroke="currentColor"
            strokeWidth="1.6"
            strokeLinecap="round"
            strokeLinejoin="round"
          />
        </svg>
        <span>No photo</span>
      </div>
    );
  }
  return (
    <img
      className={styles.photo}
      src={photoUrl(chargerId, photoId)}
      alt={alt}
      loading="lazy"
      onError={() => setFailedId(photoId)}
    />
  );
}
