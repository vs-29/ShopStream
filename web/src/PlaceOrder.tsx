import { useEffect, useState, type FormEvent } from 'react';
import { ApiError, placeOrder, readProducts, type Product } from './api';
import {
  change,
  EMPTY,
  hasRoom,
  limitNote,
  quantityOf,
  refresh,
  saveCart,
  savedCart,
  toOrder,
  total,
  type Cart,
  type CartLine,
} from './cart';
import { rupees, type Order } from './orders';

type Props = { token: string; orderStatuses: string; onPlaced: (order: Order) => void; onLoggedOut: () => void };

/** The shop for a customer: the products, and the cart that becomes one order. */
export function PlaceOrder({ token, orderStatuses, onPlaced, onLoggedOut }: Props) {
  const [products, setProducts] = useState<Product[]>([]);
  const [cart, setCart] = useState<Cart>(savedCart);
  const [address, setAddress] = useState(cart.unanswered?.order.deliveryAddress ?? 'MG Road, Pune');
  const [notes, setNotes] = useState<string[]>([]); // what changed since the customer filled the cart
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(true); // true while the products load, so the cart cannot change meanwhile

  function keep(next: Cart) {
    saveCart(next);
    setCart(next);
  }

  /** Reads the products again and compares the cart with them. Returns true when nothing in the cart changed. */
  async function loadProducts(): Promise<boolean> {
    const newest = await readProducts();
    setProducts(newest);
    const fresh = refresh(cart.lines, newest);
    setNotes(fresh.notes);
    keep({ ...cart, lines: fresh.lines });
    return fresh.notes.length === 0;
  }

  async function reload() {
    setBusy(true);
    setError('');
    try {
      // An order without an answer must be sent again exactly as it was, so leave its prices alone
      if (cart.unanswered) setProducts(await readProducts());
      else await loadProducts();
    } catch {
      setError('Could not load the products. Is the Inventory service running?');
    } finally {
      setBusy(false);
    }
  }

  useEffect(() => void reload(), []);

  // One of the customer's orders moved on, so the stock did too. Only the list: the cart is checked before ordering.
  useEffect(() => {
    if (orderStatuses) readProducts().then(setProducts, () => {}); // no answer: the old list can stay
  }, [orderStatuses]);

  // the cart remembers a product as it was when it was added; the list knows its stock of now
  const inStore = (product: Product) => products.find((p) => p.id === product.id) ?? product;

  const setLines = (lines: CartLine[]) => keep({ ...cart, lines });

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (busy || cart.lines.length === 0) return;
    setBusy(true);
    setError('');
    try {
      const order = toOrder(cart.lines, address);
      let sending = cart.unanswered;
      if (!sending || JSON.stringify(sending.order) !== JSON.stringify(order)) {
        // a new order: the customer must see today's prices and stock before we send it
        if (!(await loadProducts())) return;
        sending = { key: crypto.randomUUID(), order };
      }
      keep({ ...cart, unanswered: sending });

      const placed = await placeOrder(token, sending.key, sending.order);
      keep(EMPTY);
      setNotes([]);
      onPlaced(placed);
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) return onLoggedOut();
      if (e instanceof ApiError && e.status < 500) {
        keep({ ...cart, unanswered: null }); // a clear no: nothing was saved
        setError(e.message);
      } else {
        setError('No answer from the shop. Press the button again: you will not get two orders.');
      }
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <section>
        <h2>Products</h2>
        <div className="card">
          {!busy && !error && products.length === 0 && <p className="small">The shop has no products yet.</p>}
          <ul className="rows long">
            {products.map((product) => {
              const inCart = quantityOf(cart.lines, product.id);
              return (
                <li key={product.id} className={product.availableQty === 0 ? 'sold-out' : undefined}>
                  <span>
                    {product.name}, {product.unitSize}
                  </span>
                  <span>{rupees(product.price)}</span>
                  <span className="small left">{product.availableQty} left</span>
                  <button
                    type="button"
                    disabled={busy || !hasRoom(cart.lines, product)}
                    aria-label={`Add ${product.name}, ${product.unitSize} to cart`}
                    onClick={() => setLines(change(cart.lines, product, 1))}
                  >
                    {product.availableQty === 0 ? 'Out of stock' : inCart > 0 ? `Add to cart (${inCart})` : 'Add to cart'}
                  </button>
                </li>
              );
            })}
          </ul>
          <button type="button" disabled={busy} onClick={reload}>
            Refresh prices and stock
          </button>
        </div>
      </section>

      <section>
        <h2>Cart</h2>
        <form className="card" onSubmit={submit}>
          {cart.lines.length === 0 && <p className="small">Your cart is empty. Add something from the list above.</p>}
          <ul className="rows">
            {cart.lines.map(({ product, quantity }) => (
              <li key={product.id}>
                <span>
                  {product.name}, {product.unitSize}
                  <span className="small limit" role="status">
                    {limitNote(quantity, inStore(product))}
                  </span>
                </span>
                <span className="stepper">
                  <button
                    type="button"
                    disabled={busy}
                    aria-label={`One ${product.name} less`}
                    onClick={() => setLines(change(cart.lines, product, -1))}
                  >
                    −
                  </button>
                  <strong>{quantity}</strong>
                  <button
                    type="button"
                    disabled={busy || !hasRoom(cart.lines, inStore(product))}
                    aria-label={`One ${product.name} more`}
                    onClick={() => setLines(change(cart.lines, inStore(product), 1))}
                  >
                    +
                  </button>
                </span>
                <span>{rupees(product.price * quantity)}</span>
                <button
                  type="button"
                  disabled={busy}
                  aria-label={`Remove ${product.name}`}
                  onClick={() => setLines(cart.lines.filter((line) => line.product.id !== product.id))}
                >
                  Remove
                </button>
              </li>
            ))}
          </ul>
          <label>
            Delivery address
            <input value={address} onChange={(e) => setAddress(e.target.value)} required maxLength={300} />
          </label>
          {notes.length > 0 && (
            <div className="note" role="alert">
              {notes.map((note) => (
                <p key={note}>{note}</p>
              ))}
              <p>Please check your cart before you order.</p>
            </div>
          )}
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <div className="actions">
            <button className="primary" disabled={busy || cart.lines.length === 0}>
              {cart.lines.length > 0 ? `Place order for ${rupees(total(cart.lines))}` : 'Place order'}
            </button>
          </div>
        </form>
      </section>
    </>
  );
}
