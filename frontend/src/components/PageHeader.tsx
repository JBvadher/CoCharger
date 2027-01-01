import styles from './PageHeader.module.css';

interface Props {
  title: string;
  intro: string;
}

export default function PageHeader({ title, intro }: Props) {
  return (
    <div className={`on-dark ${styles.header}`}>
      <div className="container">
        <h1>{title}</h1>
        <p>{intro}</p>
      </div>
    </div>
  );
}
