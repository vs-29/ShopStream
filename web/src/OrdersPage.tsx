import { useEffect, useState } from 'react';
import { readOrders, type Login } from './api';
import { followOrders } from './live';
import { merge, type Order } from './orders';
import { OrderCard } from './OrderCard';
import { PlaceOrder } from './PlaceOrder';

type Props = { login: Login; onLogOut: () => void; onLoggedOut: () => void };

export function OrdersPage({ login, onLogOut, onLoggedOut }: Props) {
  const [orders, setOrders] = useState<Order[]>([]);
  const [line, setLine] = useState<'connecting' | 'live' | 'dropped'>('connecting');

  // Runs once when the page opens. The function it returns runs when the page closes.
  useEffect(
    () =>
      followOrders(login.token, {
        onConnected: async () => {
          const all = await readOrders(login);
          setOrders((shown) => merge(shown, all));
          setLine('live');
        },
        onOrder: (order) => setOrders((shown) => merge(shown, [order])),
        onDropped: () => setLine('dropped'),
        onLoggedOut,
      }),
    [login],
  );

  return (
    <>
      <header>
        <h1>ShopStream</h1>
        <span className={`line ${line}`} role="status">
          {line === 'live' ? 'Live' : line === 'connecting' ? 'Connecting…' : 'Reconnecting…'}
        </span>
        <span className="who">
          {login.name}
          {login.role === 'ADMIN' && ' (sees all orders)'}
        </span>
        <button type="button" onClick={onLogOut}>
          Log out
        </button>
      </header>

      {line === 'dropped' && (
        <p className="banner" role="alert">
          The live connection dropped, so the orders below may be out of date. Trying again…
        </p>
      )}

      <main>
        {login.role === 'CUSTOMER' && (
          <PlaceOrder
            token={login.token}
            onPlaced={(order) => setOrders((shown) => merge(shown, [order]))}
            onLoggedOut={onLoggedOut}
          />
        )}
        <section>
          <h2>{login.role === 'ADMIN' ? 'Newest orders' : 'My orders'}</h2>
          {orders.length === 0 && line === 'live' && <p className="empty">No orders yet.</p>}
          {orders.map((order) => (
            <OrderCard key={order.id} order={order} />
          ))}
        </section>
      </main>
    </>
  );
}
