import { useEffect, useState } from 'react';
import { readOrders, type AssignedRider, type Login } from './api';
import { AdminActions } from './AdminActions';
import { Header, type LineState } from './Header';
import { follow } from './live';
import { merge, type Order } from './orders';
import { OrderCard } from './OrderCard';
import { PlaceOrder } from './PlaceOrder';
import { RidersPanel, useRiders } from './RidersPanel';
import { StorePanel } from './StorePanel';

type Props = { login: Login; onLogOut: () => void; onLoggedOut: () => void };

export function OrdersPage({ login, onLogOut, onLoggedOut }: Props) {
  const [orders, setOrders] = useState<Order[]>([]);
  const [line, setLine] = useState<LineState>('connecting');
  const isAdmin = login.role === 'ADMIN';
  const riders = useRiders(isAdmin ? login.token : null);

  // The rider's name from Delivery's answer. We show it until the Order service has heard it through Kafka too.
  const [justAssigned, setJustAssigned] = useState<Record<string, AssignedRider>>({});

  const show = (order: Order) => setOrders((shown) => merge(shown, [order]));

  // Runs once when the page opens. The function it returns runs when the page closes.
  useEffect(
    () =>
      follow('/api/orders/stream', login.token, {
        onConnected: async () => {
          const all = await readOrders(login);
          setOrders((shown) => merge(shown, all));
          setLine('live');
        },
        onMessage: (data) => show(JSON.parse(data)),
        onDropped: () => setLine('dropped'),
        onLoggedOut,
      }),
    [login],
  );

  return (
    <>
      <Header line={line} onLogOut={onLogOut}>
        {login.name}
        {isAdmin && ' (sees all orders)'}
      </Header>

      <main>
        {login.role === 'CUSTOMER' && (
          <PlaceOrder
            token={login.token}
            orderStatuses={orders.map((order) => order.status).join()}
            onPlaced={show}
            onLoggedOut={onLoggedOut}
          />
        )}
        {isAdmin && <StorePanel token={login.token} onLoggedOut={onLoggedOut} />}
        {isAdmin && <RidersPanel token={login.token} riders={riders} onLoggedOut={onLoggedOut} />}
        <section>
          <h2>{isAdmin ? 'Newest orders' : 'My orders'}</h2>
          {orders.length === 0 && line === 'live' && <p className="empty">No orders yet.</p>}
          {orders.map((order) => (
            <OrderCard key={order.id} order={order} rider={order.riderName ? order : justAssigned[order.id]}>
              {isAdmin && (
                <AdminActions
                  token={login.token}
                  order={order}
                  waiting={
                    order.riderName || justAssigned[order.id]
                      ? undefined
                      : riders.waiting.find((w) => w.orderId === order.id)
                  }
                  riders={riders.list}
                  onChanged={show}
                  onAssigned={(rider) => setJustAssigned((all) => ({ ...all, [rider.orderId]: rider }))}
                  onLoggedOut={onLoggedOut}
                />
              )}
            </OrderCard>
          ))}
        </section>
      </main>
    </>
  );
}
