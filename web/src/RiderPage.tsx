import { useEffect, useRef, useState } from 'react';
import { readRiderState, riderTap, type Login, type RiderState } from './api';
import { HandOver } from './HandOver';
import { Header, type LineState } from './Header';
import { follow } from './live';
import { rupees } from './orders';
import { RiderOffer } from './RiderOffer';
import { useAction } from './useAction';

type Props = { login: Login; onLogOut: () => void; onLoggedOut: () => void };

/** The rider's page: go online, then one big button that always shows only the next step. */
export function RiderPage({ login, onLogOut, onLoggedOut }: Props) {
  const [me, setMe] = useState<RiderState | null>(null);
  const [line, setLine] = useState<LineState>('connecting');
  const { busy, error, run } = useAction(onLoggedOut);
  const newest = useRef(0);

  /** Two answers can arrive in the wrong order, so only the one we asked for last counts. */
  async function show(question: Promise<RiderState>) {
    const mine = ++newest.current;
    const answer = await question;
    if (mine === newest.current) setMe(answer);
  }

  useEffect(
    () =>
      follow('/api/rider/stream', login.token, {
        onConnected: async () => {
          await show(readRiderState(login.token));
          setLine('live');
        },
        onMessage: () => void show(readRiderState(login.token)).catch(() => {}),
        onDropped: () => setLine('dropped'),
        onLoggedOut,
      }),
    [login],
  );

  const tap = (button: string) => run(() => show(riderTap(login.token, button)));
  const delivery = me?.delivery;
  const offer = me?.offer;
  const askForCode = delivery?.status === 'PICKED_UP' && delivery.otpNeeded;

  return (
    <>
      <Header line={line} onLogOut={onLogOut}>
        {login.name} (rider)
      </Header>
      <main className="rider">
        {offer && !delivery && (
          // the key starts a new countdown for every new offer
          <RiderOffer
            key={offer.id}
            offer={offer}
            busy={busy}
            onAnswer={(answer) => tap(`offers/${offer.id}/${answer}`)}
          />
        )}
        {me && !delivery && !offer && (
          <section className="card">
            <h2>{me.status === 'AVAILABLE' ? 'You are online' : 'You are offline'}</h2>
            <p>{me.status === 'AVAILABLE' ? 'Waiting for an order…' : 'Go online to get orders.'}</p>
            <button
              type="button"
              className={me.status === 'AVAILABLE' ? 'big' : 'big primary'}
              disabled={busy}
              onClick={() => tap(me.status === 'AVAILABLE' ? 'offline' : 'online')}
            >
              {me.status === 'AVAILABLE' ? 'Go offline' : 'Go online'}
            </button>
          </section>
        )}
        {delivery && (
          <section className="card">
            <h2>Order {delivery.orderNumber}</h2>
            <dl>
              <dt>Bring to</dt>
              <dd>{delivery.dropAddress}</dd>
              <dt>Customer</dt>
              <dd>
                {delivery.customerName}
                {delivery.customerPhone && (
                  <>
                    , <a href={`tel:${delivery.customerPhone}`}>{delivery.customerPhone}</a>
                  </>
                )}
              </dd>
              <dt>Items</dt>
              <dd>{delivery.itemCount}</dd>
              <dt>Collect</dt>
              <dd>{delivery.amountToCollect === 0 ? 'Nothing, already paid' : rupees(delivery.amountToCollect)}</dd>
            </dl>
            {delivery.status === 'ASSIGNED' && !delivery.readyForPickup && (
              <p>The store is still packing this order. Wait at the pickup counter.</p>
            )}
            {askForCode ? (
              // the key makes a fresh form, without the old error, when the store locks or unlocks the order
              <HandOver
                key={String(delivery.otpLocked)}
                locked={delivery.otpLocked}
                onDeliver={(otp) => show(riderTap(login.token, `deliveries/${delivery.orderId}/delivered`, { otp }))}
                onLoggedOut={onLoggedOut}
              />
            ) : (
              <button
                type="button"
                className="big primary"
                disabled={busy || (delivery.status === 'ASSIGNED' && !delivery.readyForPickup)}
                onClick={() =>
                  tap(`deliveries/${delivery.orderId}/${delivery.status === 'ASSIGNED' ? 'picked-up' : 'delivered'}`)
                }
              >
                {delivery.status === 'ASSIGNED' ? 'Picked up' : 'Delivered'}
              </button>
            )}
          </section>
        )}
        {error && (
          <p className="error" role="alert">
            {error}
          </p>
        )}
      </main>
    </>
  );
}
