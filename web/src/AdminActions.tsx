import { useState } from 'react';
import { assignRider, markPacked, startPacking, unlockDelivery, type AssignedRider, type Rider, type WaitingOrder } from './api';
import type { Order } from './orders';
import { useAction } from './useAction';

type Props = {
  token: string;
  order: Order;
  waiting?: WaitingOrder; // only while the order has no rider
  riders: Rider[];
  onChanged: (order: Order) => void;
  onAssigned: (rider: AssignedRider) => void;
  onLoggedOut: () => void;
};

/** What an admin can do with one order: pack it. Riders are found automatically, the admin only helps if all say no. */
export function AdminActions({ token, order, waiting, riders, onChanged, onAssigned, onLoggedOut }: Props) {
  const { busy, error, run } = useAction(onLoggedOut);
  const [chosen, setChosen] = useState('');

  const free = riders.filter((rider) => rider.status === 'AVAILABLE');
  const riderId = free.some((rider) => rider.id === chosen) ? chosen : (free[0]?.id ?? '');
  const locked = riders.some((rider) => rider.lockedOrderId === order.id);

  return (
    <>
      <div className="actions admin">
        {order.status === 'CONFIRMED' && (
          <button
            type="button"
            className="primary"
            disabled={busy}
            onClick={() => run(async () => onChanged(await startPacking(token, order.id)))}
          >
            Start packing
          </button>
        )}
        {order.status === 'PACKING' && (
          <button
            type="button"
            className="primary"
            disabled={busy}
            onClick={() => run(async () => onChanged(await markPacked(token, order.id)))}
          >
            Mark packed
          </button>
        )}
        {waiting?.askedRider && <span className="small">Asking {waiting.askedRider}…</span>}
        {waiting && !waiting.askedRider && !waiting.nobodyAccepted && (
          <span className="small">Waiting for a free rider…</span>
        )}
        {waiting?.nobodyAccepted && (
          <span className="small">
            No rider has accepted yet.{' '}
            {free.length > 0 ? 'We ask again after a minute, or choose one:' : 'Nobody is free right now.'}
          </span>
        )}
        {waiting?.nobodyAccepted && free.length > 0 && (
          <>
            <select
              aria-label={`Rider for order ${order.orderNumber}`}
              value={riderId}
              onChange={(e) => setChosen(e.target.value)}
            >
              {free.map((rider) => (
                <option key={rider.id} value={rider.id}>
                  {rider.name}
                </option>
              ))}
            </select>
            <button
              type="button"
              disabled={busy}
              onClick={() => run(async () => onAssigned(await assignRider(token, order.id, riderId)))}
            >
              Assign rider
            </button>
          </>
        )}
      </div>
      {locked && (
        <div className="actions admin">
          <span className="error">The rider typed 5 wrong delivery codes. Call the customer first.</span>
          <button type="button" disabled={busy} onClick={() => run(() => unlockDelivery(token, order.id))}>
            Allow 5 more tries
          </button>
        </div>
      )}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
    </>
  );
}
