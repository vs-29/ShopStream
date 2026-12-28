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

const CANCEL_REASON: Record<NonNullable<Order['cancelReason']>, string> = {
  OUT_OF_STOCK: 'Not enough stock. You were not charged.',
  PRICE_CHANGED: 'The price changed after you ordered. You were not charged. Please order again at the new price.',
  PAYMENT_FAILED: 'The payment did not go through. The items are back on the shelf.',
};

export function OrderCard({ order }: { order: Order }) {
  return (
    <article className="card order">
      <div>
        <h3>Order {order.orderNumber}</h3>
        <p>{order.items.map((item) => `${item.quantity} × ${item.name}`).join(', ')}</p>
        <p className="small">
          {rupees(order.total)} · {new Date(order.createdAt).toLocaleString('en-IN')} · {order.deliveryAddress}
        </p>
        {order.cancelReason && <p className="error">{CANCEL_REASON[order.cancelReason]}</p>}
      </div>
      {/* a new key makes React draw the label again, which plays the short highlight */}
      <span key={order.status} className={`status ${order.status}`}>
        {STATUS[order.status]}
      </span>
    </article>
  );
}
