// Every normal call to the services. The live line is in live.ts.
import type { Order } from './orders';

export type Login = { token: string; name: string; role: 'CUSTOMER' | 'ADMIN' | 'RIDER' };
export type Product = { id: string; name: string; unitSize: string; price: number; availableQty: number };
export type Category = { id: number; name: string };
export type NewProduct = { name: string; unitSize: string; categoryId: number; price: number };
export type NewOrder = {
  deliveryAddress: string;
  lines: { productId: string; name: string; quantity: number; unitPrice: number }[];
};

export type Rider = {
  id: string;
  name: string;
  phone: string;
  status: 'OFFLINE' | 'AVAILABLE' | 'ON_DELIVERY';
  active: boolean;
  freeSince: string | null; // the place in the queue: the oldest is asked first
  lockedOrderId: string | null; // the order this rider cannot hand over after 5 wrong codes
};
/** An order without a rider. askedRider is being asked right now. */
export type WaitingOrder = { orderId: string; askedRider: string | null; nobodyAccepted: boolean };
export type AssignedRider = { orderId: string; riderName: string; riderPhone: string };

/** What a rider sees: their own status, and the one order they are busy with. */
export type RiderState = {
  name: string;
  status: Rider['status'];
  delivery: {
    orderId: string;
    orderNumber: number;
    status: 'ASSIGNED' | 'PICKED_UP';
    readyForPickup: boolean;
    dropAddress: string;
    customerName: string;
    customerPhone: string | null;
    itemCount: number;
    amountToCollect: number;
    otpNeeded: boolean;
    otpLocked: boolean;
  } | null;
  offer: Offer | null;
};

/** "Do you want this order?" The rider has millisLeft to answer. */
export type Offer = {
  id: string;
  orderNumber: number;
  itemCount: number;
  dropAddress: string;
  millisLeft: number;
};

/** The service answered, but with an error. status is the HTTP number, such as 401. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
  }
}

type Options = { token?: string; key?: string; body?: unknown; method?: 'POST' };

async function call<T>(path: string, options: Options = {}): Promise<T> {
  const headers: Record<string, string> = {};
  if (options.token) headers['Authorization'] = `Bearer ${options.token}`;
  if (options.key) headers['Idempotency-Key'] = options.key;
  if (options.body) headers['Content-Type'] = 'application/json';

  const answer = await fetch(path, {
    method: options.method ?? (options.body ? 'POST' : 'GET'),
    headers,
    body: options.body ? JSON.stringify(options.body) : undefined,
  });
  if (!answer.ok) throw new ApiError(answer.status, await reason(answer));
  return answer.status === 204 ? (undefined as T) : answer.json(); // 204 means: done, and nothing to read
}

/** Our services explain errors as Problem Details: { detail, errors: { field: message } }. */
async function reason(answer: Response): Promise<string> {
  const problem = await answer.json().catch(() => null);
  if (problem?.errors) {
    return Object.entries(problem.errors)
      .map(([field, message]) => `${field}: ${message}`)
      .join(', ');
  }
  return problem?.detail ?? `The service did not answer properly (${answer.status}). Is it running?`;
}

export const logIn = (email: string, password: string) =>
  call<Login>('/api/auth/login', { body: { email, password } });

export const signUp = (name: string, email: string, phone: string, password: string) =>
  call<Login>('/api/auth/signup', { body: { name, email, phone, password } });

/** The service hands out 20 products at a time, so ask for every page. */
export async function readProducts(): Promise<Product[]> {
  const all: Product[] = [];
  for (let page = 0, pages = 1; page < pages; page++) {
    const answer = await call<{ items: Product[]; totalPages: number }>(`/api/products?page=${page}`);
    all.push(...answer.items);
    pages = answer.totalPages;
  }
  return all;
}

/** A customer gets their own orders, an admin the 50 newest of everyone. */
export const readOrders = (login: Login) =>
  call<Order[]>(login.role === 'ADMIN' ? '/api/orders' : '/api/orders/mine', { token: login.token });

export const placeOrder = (token: string, key: string, order: NewOrder) =>
  call<Order>('/api/orders', { token, key, body: order });

// ---- admin ----

const MAIN_STORE = 1; // the one store that Inventory creates

export const readCategories = () => call<Category[]>('/api/categories');

/** A negative amount takes stock away. Inventory refuses to go below zero. */
export const changeStock = (token: string, productId: string, amount: number) =>
  call<unknown>('/api/stock/adjust', {
    token,
    body: { storeId: MAIN_STORE, productId, amount, reason: amount > 0 ? 'Added on the admin page' : 'Reduced on the admin page' },
  });

/**
 * Every product needs its own sku, a short code. We make it from the name and the size: "Milk", "1 l" is MILK-1-L.
 * So adding the same item twice by accident is refused, because its sku is already taken.
 */
export async function createProduct(token: string, product: NewProduct) {
  const sku = `${product.name} ${product.unitSize}`
    .toUpperCase()
    .replace(/[^\p{L}\p{M}\p{N}.]+/gu, '-')
    .slice(0, 50);
  try {
    return await call<{ id: string }>('/api/products', { token, body: { ...product, sku } });
  } catch (e) {
    if (!(e instanceof ApiError && e.status === 409)) throw e;
    throw new ApiError(409, 'An item with this name and size already exists.');
  }
}

export const startPacking = (token: string, orderId: string) =>
  call<Order>(`/api/orders/${orderId}/packing`, { token, method: 'POST' });

export const markPacked = (token: string, orderId: string) =>
  call<Order>(`/api/orders/${orderId}/packed`, { token, method: 'POST' });

export const readRiders = (token: string) => call<Rider[]>('/api/riders', { token });

export const createRider = (token: string, name: string, phone: string, pin: string) =>
  call<Rider>('/api/riders', { token, body: { name, phone, pin } });

export const deactivateRider = (token: string, riderId: string) =>
  call<Rider>(`/api/riders/${riderId}/deactivate`, { token, method: 'POST' });

export const readWaitingOrders = (token: string) => call<WaitingOrder[]>('/api/deliveries/waiting', { token });

/** By hand, for an order that no rider accepts. */
export const assignRider = (token: string, orderId: string, riderId: string) =>
  call<AssignedRider>(`/api/deliveries/${orderId}/assign`, { token, body: { riderId } });

/** After 5 wrong delivery codes: gives the rider 5 new tries. */
export const unlockDelivery = (token: string, orderId: string) =>
  call<void>(`/api/deliveries/${orderId}/unlock`, { token, method: 'POST' });

// ---- rider ----

export const logInRider = (phone: string, pin: string) => call<Login>('/api/rider/login', { body: { phone, pin } });

export const readRiderState = (token: string) => call<RiderState>('/api/rider/me', { token });

/** The rider's buttons. Each one answers with the rider's new state. */
export const riderTap = (token: string, button: string, body?: { otp: string }) =>
  call<RiderState>(`/api/rider/${button}`, { token, method: 'POST', body });
