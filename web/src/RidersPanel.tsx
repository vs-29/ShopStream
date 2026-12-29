import { useEffect, useState, type FormEvent } from 'react';
import { createRider, deactivateRider, readRiders, type Rider } from './api';
import { follow } from './live';
import { useAction } from './useAction';

const STATUS: Record<Rider['status'], string> = {
  OFFLINE: 'Offline',
  AVAILABLE: 'Free',
  ON_DELIVERY: 'On a delivery',
};

type Riders = { list: Rider[]; connected: boolean };

/** The riders, always up to date. token is null for a customer, who may not see them. */
export function useRiders(token: string | null): Riders {
  const [riders, setRiders] = useState<Riders>({ list: [], connected: false });

  useEffect(() => {
    if (!token) return;
    // The message only says "something changed". We ask for the list again, and keep only the newest answer.
    let newest = 0;
    async function load() {
      const mine = ++newest;
      const list = await readRiders(token!);
      if (mine === newest) setRiders({ list, connected: true });
    }
    return follow('/api/rider/stream', token, {
      onConnected: load,
      onMessage: () => void load().catch(() => {}), // the line reconnects by itself, and then loads again
      onDropped: () => setRiders((now) => ({ ...now, connected: false })),
      onLoggedOut: () => {}, // the orders on the same page notice this too
    });
  }, [token]);

  return riders;
}

export function RidersPanel({ token, riders, onLoggedOut }: { token: string; riders: Riders; onLoggedOut: () => void }) {
  const { busy, error, run } = useAction(onLoggedOut);

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const field = (name: string) => String(new FormData(form).get(name));
    void run(async () => {
      await createRider(token, field('name'), field('phone'), field('pin'));
      form.reset();
    });
  }

  return (
    <section>
      <h2>Riders</h2>
      <div className="card">
        {!riders.connected && <p className="small">Not connected to the Delivery service. Is it running?</p>}
        {riders.connected && riders.list.length === 0 && <p className="small">No riders yet. Create the first one.</p>}
        <ul className="riders">
          {riders.list.map((rider) => (
            <li key={rider.id}>
              <span>
                {rider.name}, {rider.phone}
              </span>
              <span className={`status ${rider.lockedOrderId ? 'CANCELLED' : rider.status}`}>
                {rider.lockedOrderId ? 'Needs help' : rider.active ? STATUS[rider.status] : 'Switched off'}
              </span>
              {rider.active && rider.status !== 'ON_DELIVERY' && (
                <button
                  type="button"
                  disabled={busy}
                  aria-label={`Switch off ${rider.name}`}
                  onClick={() => run(async () => void (await deactivateRider(token, rider.id)))}
                >
                  Switch off
                </button>
              )}
            </li>
          ))}
        </ul>
        <form className="new-rider" onSubmit={submit}>
          <label>
            Name
            <input name="name" required maxLength={100} />
          </label>
          <label>
            Phone
            <input name="phone" type="tel" required placeholder="10 digits" />
          </label>
          <label>
            PIN
            <input name="pin" inputMode="numeric" autoComplete="off" required pattern="[0-9]{4}" placeholder="4 digits" />
          </label>
          <button disabled={busy}>Create rider</button>
        </form>
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
      </div>
    </section>
  );
}
