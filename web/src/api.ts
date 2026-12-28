// Every normal call to the services. The live line is in live.ts.
import type { Order } from './orders';

export type Login = { token: string; name: string; role: 'CUSTOMER' | 'ADMIN' };
export type Product = { id: string; name: string; unitSize: string; price: number };
export type NewOrder = {
  deliveryAddress: string;
  lines: { productId: string; name: string; quantity: number; unitPrice: number }[];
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

async function call<T>(path: string, options: { token?: string; key?: string; body?: unknown } = {}): Promise<T> {
  const headers: Record<string, string> = {};
  if (options.token) headers['Authorization'] = `Bearer ${options.token}`;
  if (options.key) headers['Idempotency-Key'] = options.key;
  if (options.body) headers['Content-Type'] = 'application/json';

  const answer = await fetch(path, {
    method: options.body ? 'POST' : 'GET',
    headers,
    body: options.body ? JSON.stringify(options.body) : undefined,
  });
  if (!answer.ok) throw new ApiError(answer.status, await reason(answer));
  return answer.json();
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

export const readProducts = () => call<{ items: Product[] }>('/api/products').then((page) => page.items);

/** A customer gets their own orders, an admin the 50 newest of everyone. */
export const readOrders = (login: Login) =>
  call<Order[]>(login.role === 'ADMIN' ? '/api/orders' : '/api/orders/mine', { token: login.token });

export const placeOrder = (token: string, key: string, order: NewOrder) =>
  call<Order>('/api/orders', { token, key, body: order });
