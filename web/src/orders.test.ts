import { expect, it } from 'vitest';
import { merge, type Order } from './orders';

const order = (id: string, orderNumber: number, version: number, status: Order['status']): Order => ({
  id,
  orderNumber,
  version,
  status,
  cancelReason: null,
  cancelledProductId: null,
  deliveryAddress: 'MG Road, Pune',
  riderName: null,
  riderPhone: null,
  deliveryOtp: null,
  items: [],
  total: 6000,
  createdAt: '2026-12-29T10:00:00Z',
});

it('shows a new order above the older ones', () => {
  const shown = merge([order('a', 1001, 0, 'PLACED')], [order('b', 1002, 0, 'PLACED')]);
  expect(shown.map((o) => o.orderNumber)).toEqual([1002, 1001]);
});

it('replaces an order with its newer version', () => {
  const shown = merge([order('a', 1001, 0, 'PLACED')], [order('a', 1001, 1, 'CONFIRMED')]);
  expect(shown.map((o) => o.status)).toEqual(['CONFIRMED']);
});

it('ignores an older version that arrives late', () => {
  const shown = merge([order('a', 1001, 1, 'CONFIRMED')], [order('a', 1001, 0, 'PLACED')]);
  expect(shown.map((o) => o.status)).toEqual(['CONFIRMED']);
});
