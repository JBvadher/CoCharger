interface Props {
  message: string;
  onRetry: () => void;
}

export default function LoadError({ message, onRetry }: Props) {
  return (
    <div className="stack">
      <p role="alert" className="alert">
        {message}
      </p>
      <button type="button" className="button button-outline" onClick={onRetry}>
        Try again
      </button>
    </div>
  );
}
