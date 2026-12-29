import { useState } from 'react';
import { assignRider, markPacked, startPacking, unlockDelivery, type AssignedRider, type Rider } from './api';
import type { Order } from './orders';
import { useAction } from './useAction';

type Props = {
  token: string;
  order: Order;
  hasRider: boolean;
  riders: Rider[];
  onChanged: (order: Order) => void;
  onAssigned: (rider: AssignedRider) => void;
  onLoggedOut: () => void;
};

/** What an admin can do with one order: pack it, and choose a rider. In any order. */
export function AdminActions({ token, order, hasRider, riders, onChanged, onAssigned, onLoggedOut }: Props) {
  const { busy, error, run } = useAction(onLoggedOut);
  const [chosen, setChosen] = useState('');

  const free = riders.filter((rider) => rider.status === 'AVAILABLE');
  const riderId = free.some((rider) => rider.id === chosen) ? chosen : (free[0]?.id ?? '');
  const locked = riders.some((rider) => rider.lockedOrderId === order.id);
  const needsRider = !hasRider && ['CONFIRMED', 'PACKING', 'PACKED'].includes(order.status);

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
        {needsRider && free.length === 0 && <span className="small">No rider is free right now</span>}
        {needsRider && free.length > 0 && (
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
