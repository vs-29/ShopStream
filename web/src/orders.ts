export type OrderStatus =
  | 'PLACED'
  | 'CONFIRMED'
  | 'PACKING'
  | 'PACKED'
  | 'OUT_FOR_DELIVERY'
  | 'DELIVERED'
  | 'CANCELLED';

export type Order = {
  id: string;
  orderNumber: number;
  status: OrderStatus;
  cancelReason: 'OUT_OF_STOCK' | 'PRICE_CHANGED' | 'PAYMENT_FAILED' | 'TIMEOUT' | null;
  cancelledProductId: string | null; // the item that was out of stock or changed its price
  deliveryAddress: string;
  riderName: string | null; // empty until a rider accepts
  riderPhone: string | null;
  deliveryOtp: string | null; // only for the customer, and only while the rider is on the way
  items: { productId: string; name: string; quantity: number; unitPrice: number }[];
  total: number;
  createdAt: string;
  version: number; // 0 for a new order, and 1 higher after every change
};

/** The page shows `shown`, and then hears about `incoming`, the same order. Which of the two should it show now? */
export function newer(shown: Order, incoming: Order): Order {
  // ---- P7, YOUR TURN: never go back to an older status ----
  // Two messages about one order can arrive in the wrong order. Then "CONFIRMED" (version 1) is already
  // on the page when "PLACED" (version 0) arrives late, and the order must not jump back to PLACED.

  if (incoming.version < shown.version) {
    return shown;
  }
  return incoming;
}

/** Adds the incoming orders to the ones on the page. Highest order number first. */
export function merge(shown: Order[], incoming: Order[]): Order[] {
  const byId = new Map(shown.map((order) => [order.id, order]));
  for (const order of incoming) {
    const current = byId.get(order.id);
    byId.set(order.id, current ? newer(current, order) : order);
  }
  return [...byId.values()].sort((a, b) => b.orderNumber - a.orderNumber);
}

/** Prices are in paise, so 3200 becomes ₹32.00. */
export const rupees = (paise: number) =>
  (paise / 100).toLocaleString('en-IN', { style: 'currency', currency: 'INR' });
