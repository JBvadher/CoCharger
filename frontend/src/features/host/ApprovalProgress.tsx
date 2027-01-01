import type { ListingStatus } from './api';
import styles from './ApprovalProgress.module.css';

const STAGES = ['Draft', 'Submitted', 'In review', 'Approved', 'Live'];

const STAGE_OF: Partial<Record<ListingStatus, number>> = {
  DRAFT: 0,
  REJECTED: 0,
  SUBMITTED: 1,
  UNDER_REVIEW: 2,
  APPROVED: 3,
  PUBLISHED: 4,
};

/** Where a listing is on its way to going live. Nothing for listings that were taken offline. */
export default function ApprovalProgress({ status }: { status: ListingStatus }) {
  const reached = STAGE_OF[status];
  if (reached === undefined) return null;
  return (
    <ol className={styles.stages} aria-label="Approval progress">
      {STAGES.map((stage, index) => (
        <li
          key={stage}
          className={index <= reached ? styles.reached : undefined}
          aria-current={index === reached ? 'step' : undefined}
        >
          {stage}
        </li>
      ))}
    </ol>
  );
}
