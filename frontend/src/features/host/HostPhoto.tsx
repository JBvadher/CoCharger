import { useEffect, useState } from 'react';
import { getPhoto } from './api';
import styles from './HostPhoto.module.css';

/** A photo of the host's own listing. Unpublished photos are private, so an <img> cannot load them by address. */
export default function HostPhoto({ listingId, photoId, alt }: { listingId: number; photoId?: number; alt: string }) {
  const [url, setUrl] = useState('');
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    if (photoId === undefined) return;
    let objectUrl = '';
    let current = true;
    getPhoto(listingId, photoId).then(
      (photo) => {
        if (!current) return;
        objectUrl = URL.createObjectURL(photo);
        setUrl(objectUrl);
      },
      () => current && setFailed(true),
    );
    return () => {
      current = false;
      URL.revokeObjectURL(objectUrl);
    };
  }, [listingId, photoId]);

  if (url) return <img className={styles.photo} src={url} alt={alt} />;
  const note = failed ? 'Photo could not be loaded' : photoId === undefined ? 'No photo' : 'Loading…';
  return <div className={styles.photo}>{note}</div>;
}
