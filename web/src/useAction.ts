import { useState } from 'react';
import { ApiError } from './api';

/** Runs the work behind a button: blocks a second tap while it is busy, and keeps the error to show. */
export function useAction(onLoggedOut: () => void) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function run(work: () => Promise<void>) {
    if (busy) return;
    setBusy(true);
    setError('');
    try {
      await work();
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) return onLoggedOut();
      setError(e instanceof ApiError ? e.message : 'No answer. Is the service running?');
    } finally {
      setBusy(false);
    }
  }

  return { busy, error, run };
}
