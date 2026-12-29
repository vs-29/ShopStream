// The cart lives only in this browser tab. The services first hear about it when the order is placed.
import type { NewOrder, Product } from './api';
import { rupees } from './orders';

export type CartLine = { product: Product; quantity: number };

/**
 * unanswered: an order we sent without getting an answer, so we do not know whether it was saved. Sending it again
 * with the same key is safe: the Order service then returns the first order, not a second one.
 */
export type Cart = { lines: CartLine[]; unanswered: { key: string; order: NewOrder } | null };

export const EMPTY: Cart = { lines: [], unanswered: null };

// the same limits as the Order service, see NewOrder.java
export const MAX_QUANTITY = 5;
export const MAX_PRODUCTS = 20;

export const quantityOf = (lines: CartLine[], productId: string) =>
  lines.find((line) => line.product.id === productId)?.quantity ?? 0;

/** Can one more of this product go into the cart? Never more than the store has. */
export function hasRoom(lines: CartLine[], product: Product): boolean {
  const quantity = quantityOf(lines, product.id);
  if (quantity >= Math.min(MAX_QUANTITY, product.availableQty)) return false;
  return quantity > 0 || lines.length < MAX_PRODUCTS;
}

/** Why the cart cannot hold more of this product. Empty while it still can. */
export function limitNote(quantity: number, product: Product): string {
  if (quantity < Math.min(MAX_QUANTITY, product.availableQty)) return '';
  if (product.availableQty === 0) return 'Out of stock';
  return product.availableQty < MAX_QUANTITY
    ? `Only ${product.availableQty} left in stock`
    : `You can order at most ${MAX_QUANTITY} of each item`;
}

/** change is 1 for one more, and -1 for one less. A line that reaches 0 leaves the cart. */
export function change(lines: CartLine[], product: Product, by: 1 | -1): CartLine[] {
  if (by === 1 && !hasRoom(lines, product)) return lines;
  if (quantityOf(lines, product.id) === 0) return by === 1 ? [...lines, { product, quantity: 1 }] : lines;
  return lines
    .map((line) => (line.product.id === product.id ? { ...line, quantity: line.quantity + by } : line))
    .filter((line) => line.quantity > 0);
}

export const total = (lines: CartLine[]) =>
  lines.reduce((sum, line) => sum + line.product.price * line.quantity, 0);

/** Compares the cart with the shop's products of this moment. notes tells the customer what is different. */
export function refresh(lines: CartLine[], products: Product[]): { lines: CartLine[]; notes: string[] } {
  const notes: string[] = [];
  const fresh: CartLine[] = [];
  for (const line of lines) {
    const now = products.find((product) => product.id === line.product.id);
    if (!now) {
      notes.push(`${line.product.name} is no longer sold, so it left your cart.`);
      continue;
    }
    if (now.availableQty === 0) {
      notes.push(`${now.name} is out of stock, so it left your cart.`);
      continue;
    }
    if (now.availableQty < line.quantity) {
      notes.push(`Only ${now.availableQty} × ${now.name} left, so your cart now has ${now.availableQty}.`);
    }
    if (now.price !== line.product.price) {
      notes.push(`${now.name} now costs ${rupees(now.price)} instead of ${rupees(line.product.price)}.`);
    }
    fresh.push({ product: now, quantity: Math.min(line.quantity, now.availableQty) });
  }
  return { lines: fresh, notes };
}

export const toOrder = (lines: CartLine[], deliveryAddress: string): NewOrder => ({
  deliveryAddress,
  // unitPrice is the price the customer saw; Inventory refuses the order if it has changed
  lines: lines.map(({ product, quantity }) => ({
    productId: product.id,
    name: product.name,
    quantity,
    unitPrice: product.price,
  })),
});

// ---- sessionStorage: a refresh keeps the cart, closing the tab empties it ----

const STORAGE_KEY = 'shopstream.cart';

export function savedCart(): Cart {
  const saved = sessionStorage.getItem(STORAGE_KEY);
  return saved ? JSON.parse(saved) : EMPTY;
}

export const saveCart = (cart: Cart) => sessionStorage.setItem(STORAGE_KEY, JSON.stringify(cart));

export const forgetCart = () => sessionStorage.removeItem(STORAGE_KEY);
