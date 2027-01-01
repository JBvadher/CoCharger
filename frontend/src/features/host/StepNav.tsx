import { Link } from 'react-router';
import { mayLeave } from '../../lib/unsavedChanges';
import styles from './StepNav.module.css';

interface Props {
  label: string;
  steps: { to: string; label: string; done: boolean }[];
  current: string;
  /** The page after the steps, such as the overview. */
  last: { to: string; label: string };
  /** Counts the finished steps. Left out once there is nothing left to finish. */
  progress: boolean;
}

/** How far a multi-step form is, and a way to each step. */
export default function StepNav({ label, steps, current, last, progress }: Props) {
  const done = steps.filter((step) => step.done).length;
  const summary = `${done} of ${steps.length} steps done`;
  return (
    <nav aria-label={label} className={styles.nav}>
      {progress && (
        <>
          <p className={styles.summary}>{summary}</p>
          <progress value={done} max={steps.length} aria-label={summary} />
        </>
      )}
      <ol className={styles.steps}>
        {[...steps, { ...last, done: false }].map((step, index) => (
          <li key={step.to}>
            <Link
              to={step.to}
              aria-current={step.to === current ? 'step' : undefined}
              onClick={(event) => !mayLeave() && event.preventDefault()}
            >
              <span className={progress && step.done ? styles.done : styles.mark} aria-hidden="true">
                {progress && step.done ? '✓' : index + 1}
              </span>
              <span>
                {step.label}
                {progress && step.done && <span className="visually-hidden"> (done)</span>}
              </span>
            </Link>
          </li>
        ))}
      </ol>
    </nav>
  );
}
