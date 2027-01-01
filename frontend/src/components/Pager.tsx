import styles from './Page.module.css';

interface Props {
  /** Starts at 1. */
  page: number;
  totalPages: number;
  onShow: (page: number) => void;
}

/** Previous and next below a list; nothing when there is only one page. */
export default function Pager({ page, totalPages, onShow }: Props) {
  if (totalPages <= 1) return null;
  return (
    <nav aria-label="Pages" className={styles.actions}>
      <button type="button" className="button button-outline" disabled={page <= 1} onClick={() => onShow(page - 1)}>
        Previous
      </button>
      <span>
        Page {page} of {totalPages}
      </span>
      <button
        type="button"
        className="button button-outline"
        disabled={page >= totalPages}
        onClick={() => onShow(page + 1)}
      >
        Next
      </button>
    </nav>
  );
}
