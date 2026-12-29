import type { ReactNode } from 'react';
import { rupees, type Order, type OrderStatus } from './orders';

const STATUS: Record<OrderStatus, string> = {
  PLACED: 'Placed',
  CONFIRMED: 'Confirmed',
  PACKING: 'Packing',
  PACKED: 'Packed',
  OUT_FOR_DELIVERY: 'Out for delivery',
  DELIVERED: 'Delivered',
  CANCELLED: 'Cancelled',
};

function cancelReason(order: Order): string {
  // older orders do not say which item was the problem
  const item = order.items.find((i) => i.productId === order.cancelledProductId)?.name;
  switch (order.cancelReason) {
    case 'OUT_OF_STOCK':
      return `Not enough stock${item ? ` of ${item}` : ''}. You were not charged.`;
    case 'PRICE_CHANGED':
      return `The price${item ? ` of ${item}` : ''} changed after you ordered. You were not charged. Please order again at the new price.`;
    case 'TIMEOUT':
      return 'We could not take the payment in time, so we cancelled the order. If any money was taken, you get it back.';
    default:
      return 'The payment did not go through. The items are back on the shelf.';
  }
}

type Props = {
  order: Order;
  rider?: { riderName: string | null; riderPhone: string | null };
  children?: ReactNode; // the admin's buttons
};

export function OrderCard({ order, rider, children }: Props) {
  return (
    <article className="card order">
      <div>
        <h3>Order {order.orderNumber}</h3>
        <p>{order.items.map((item) => `${item.quantity} × ${item.name}`).join(', ')}</p>
        <p className="small">
          {rupees(order.total)} · {new Date(order.createdAt).toLocaleString('en-IN')} · {order.deliveryAddress}
        </p>
        {rider?.riderName && (
          <p className="small">
            Rider: {rider.riderName}, {rider.riderPhone}
          </p>
        )}
        {order.deliveryOtp && (
          <div className="otp">
            <span className="small">Delivery code</span>
            <strong>{order.deliveryOtp}</strong>
            <span className="small">Tell it to the rider only when you have your order.</span>
          </div>
        )}
        {order.cancelReason && <p className="error">{cancelReason(order)}</p>}
        {children}
      </div>
      {/* a new key makes React draw the label again, which plays the short highlight */}
      <span key={order.status} className={`status ${order.status}`}>
        {STATUS[order.status]}
      </span>
    </article>
  );
}
