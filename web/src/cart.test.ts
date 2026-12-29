import { expect, it } from 'vitest';
import type { Product } from './api';
import { change, hasRoom, limitNote, quantityOf, refresh, toOrder, total, type CartLine } from './cart';

const product = (id: string, price: number, availableQty = 10): Product => ({
  id,
  name: id,
  unitSize: '1 l',
  price,
  availableQty,
});
const milk = product('Milk', 6000);
const bread = product('Bread', 4500);

it('adds the same product to one line, and other products to their own', () => {
  const cart = change(change(change([], milk, 1), bread, 1), milk, 1);
  expect(cart.map((line) => [line.product.id, line.quantity])).toEqual([
    ['Milk', 2],
    ['Bread', 1],
  ]);
  expect(total(cart)).toBe(2 * 6000 + 4500);
});

it('removes a line when its last item is taken out', () => {
  expect(change([{ product: milk, quantity: 1 }], milk, -1)).toEqual([]);
});

it('stops at 5 of one product and at 20 products', () => {
  const five: CartLine[] = [{ product: milk, quantity: 5 }];
  expect(quantityOf(change(five, milk, 1), 'Milk')).toBe(5);

  const twenty = Array.from({ length: 20 }, (_, i) => ({ product: product(`p${i}`, 100), quantity: 1 }));
  expect(change(twenty, milk, 1)).toHaveLength(20);
  expect(hasRoom(twenty, product('p0', 100))).toBe(true); // one more of a product that is already there is fine
});

it('never holds more than the store has', () => {
  expect(change([], product('Chips', 2000, 0), 1)).toEqual([]);
  const two = product('Chips', 2000, 2);
  expect(quantityOf(change([{ product: two, quantity: 2 }], two, 1), 'Chips')).toBe(2);
});

it('says why one more is not possible: the stock, or the limit of 5', () => {
  expect(limitNote(1, product('Chips', 2000, 2))).toBe('');
  expect(limitNote(2, product('Chips', 2000, 2))).toBe('Only 2 left in stock');
  expect(limitNote(5, product('Chips', 2000, 5))).toBe('You can order at most 5 of each item');
  expect(limitNote(5, product('Chips', 2000, 9))).toBe('You can order at most 5 of each item');
});

it('lowers or drops a line when others bought the stock, and says so', () => {
  const cart = [{ product: milk, quantity: 3 }, { product: bread, quantity: 1 }];
  const { lines, notes } = refresh(cart, [product('Milk', 6000, 2), product('Bread', 4500, 0)]);
  expect(lines.map((line) => [line.product.id, line.quantity])).toEqual([['Milk', 2]]);
  expect(notes).toHaveLength(2);
});

it('takes over new prices and says so', () => {
  const { lines, notes } = refresh([{ product: milk, quantity: 2 }], [product('Milk', 6500), bread]);
  expect(total(lines)).toBe(13000);
  expect(notes).toHaveLength(1);
});

it('drops a product that is no longer sold and says so', () => {
  const { lines, notes } = refresh([{ product: milk, quantity: 2 }, { product: bread, quantity: 1 }], [bread]);
  expect(lines.map((line) => line.product.id)).toEqual(['Bread']);
  expect(notes).toHaveLength(1);
});

it('has nothing to say when nothing changed', () => {
  expect(refresh([{ product: milk, quantity: 2 }], [milk]).notes).toEqual([]);
});

it('puts every line of the cart in one order', () => {
  const order = toOrder([{ product: milk, quantity: 2 }, { product: bread, quantity: 1 }], 'MG Road, Pune');
  expect(order.lines).toEqual([
    { productId: 'Milk', name: 'Milk', quantity: 2, unitPrice: 6000 },
    { productId: 'Bread', name: 'Bread', quantity: 1, unitPrice: 4500 },
  ]);
});
