import { useRef, useState } from 'react';
import ChargerPhoto from './ChargerPhoto';
import styles from './PhotoGallery.module.css';

interface Props {
  chargerId: number;
  photoIds: number[];
  name: string;
}

/** One photo at a time: swipe it, use the buttons, or pick a small picture. */
export default function PhotoGallery({ chargerId, photoIds, name }: Props) {
  const track = useRef<HTMLUListElement>(null);
  const [current, setCurrent] = useState(0);

  if (photoIds.length < 2) return <ChargerPhoto chargerId={chargerId} photoId={photoIds[0]} alt={name} />;

  const show = (index: number) => track.current!.scrollTo({ left: index * track.current!.clientWidth });

  return (
    <div className={styles.gallery} role="group" aria-label="Photos">
      <ul
        ref={track}
        className={styles.track}
        tabIndex={0}
        aria-label="Photo viewer"
        onScroll={({ currentTarget: { scrollLeft, clientWidth } }) => setCurrent(Math.round(scrollLeft / clientWidth))}
      >
        {photoIds.map((photoId, index) => (
          <li key={photoId}>
            <ChargerPhoto
              chargerId={chargerId}
              photoId={photoId}
              alt={`${name}, photo ${index + 1} of ${photoIds.length}`}
            />
          </li>
        ))}
      </ul>
      <div className={styles.bar}>
        <ul className={styles.thumbs}>
          {photoIds.map((photoId, index) => (
            <li key={photoId}>
              <button
                type="button"
                aria-label={`Show photo ${index + 1}`}
                aria-current={index === current}
                onClick={() => show(index)}
              >
                <ChargerPhoto chargerId={chargerId} photoId={photoId} alt="" />
              </button>
            </li>
          ))}
        </ul>
        <div className={styles.step}>
          <button type="button" aria-label="Previous photo" disabled={current === 0} onClick={() => show(current - 1)}>
            ‹
          </button>
          <button
            type="button"
            aria-label="Next photo"
            disabled={current === photoIds.length - 1}
            onClick={() => show(current + 1)}
          >
            ›
          </button>
        </div>
      </div>
    </div>
  );
}
