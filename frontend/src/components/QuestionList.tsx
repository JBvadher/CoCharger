import styles from './QuestionList.module.css';

export interface Question {
  question: string;
  answer: string;
}

export default function QuestionList({ items }: { items: Question[] }) {
  return (
    <div className={styles.list}>
      {items.map((item) => (
        <details key={item.question}>
          <summary>{item.question}</summary>
          <p>{item.answer}</p>
        </details>
      ))}
    </div>
  );
}
