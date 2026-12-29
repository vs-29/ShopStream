import type { FormEvent } from 'react';
import { useAction } from './useAction';

type Props = { locked: boolean; onDeliver: (otp: string) => Promise<void>; onLoggedOut: () => void };

/** The last step at the door: the customer says the code, and the rider types it. */
export function HandOver({ locked, onDeliver, onLoggedOut }: Props) {
  const { busy, error, run } = useAction(onLoggedOut);

  if (locked) {
    return (
      <p className="error" role="alert">
        Too many wrong codes. Call the store and ask them to unlock this order.
      </p>
    );
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const otp = String(new FormData(event.currentTarget).get('otp'));
    void run(() => onDeliver(otp));
  }

  return (
    <form onSubmit={submit}>
      <label>
        Delivery code from the customer
        <input
          name="otp"
          className="code"
          inputMode="numeric"
          autoComplete="off"
          required
          maxLength={4}
          pattern="[0-9]{4}"
          title="4 digits"
        />
      </label>
      <button className="big primary" disabled={busy}>
        Delivered
      </button>
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </form>
  );
}
