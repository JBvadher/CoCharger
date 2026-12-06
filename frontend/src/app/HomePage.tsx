import { useEffect, useState } from 'react';
import { apiGet } from '../api/client';
import { ApiError } from '../api/errors';

type HealthState = { kind: 'loading' } | { kind: 'up' } | { kind: 'down'; message: string };

export default function HomePage() {
  const [health, setHealth] = useState<HealthState>({ kind: 'loading' });

  useEffect(() => {
    const controller = new AbortController();
    apiGet<{ status: string }>('/health', { signal: controller.signal })
      .then((body) =>
        setHealth(body.status === 'UP' ? { kind: 'up' } : { kind: 'down', message: `Status ${body.status}` }),
      )
      .catch((error: unknown) => {
        if (controller.signal.aborted) return;
        setHealth({ kind: 'down', message: error instanceof ApiError ? error.message : 'Backend is not reachable.' });
      });
    return () => controller.abort();
  }, []);

  return (
    <section>
      <h1>EVShare</h1>
      <p>Find and book EV chargers shared by hosts near you.</p>
      <p role="status" className={`health health-${health.kind}`}>
        {health.kind === 'loading' && 'Checking backend…'}
        {health.kind === 'up' && 'Backend: UP'}
        {health.kind === 'down' && `Backend: unavailable (${health.message})`}
      </p>
    </section>
  );
}
