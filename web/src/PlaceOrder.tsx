import { useEffect, useRef, useState, type FormEvent } from 'react';
import { ApiError, placeOrder, readProducts, type NewOrder, type Product } from './api';
import { rupees, type Order } from './orders';

type Props = { token: string; onPlaced: (order: Order) => void; onLoggedOut: () => void };

export function PlaceOrder({ token, onPlaced, onLoggedOut }: Props) {
  const [products, setProducts] = useState<Product[]>([]);
  const [productId, setProductId] = useState('');
  const [quantity, setQuantity] = useState(1);
  const [address, setAddress] = useState('MG Road, Pune');
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);

  // One request key per checkout. If no answer came, we do not know whether the order was saved. Trying the same
  // order again with the same key is safe: the Order service then returns the first order, not a second one.
  const checkout = useRef<{ key: string; order: string } | null>(null);

  async function loadProducts() {
    try {
      const items = await readProducts();
      setProducts(items);
      setProductId((chosen) => (items.some((p) => p.id === chosen) ? chosen : (items[0]?.id ?? '')));
      setError('');
    } catch {
      setError('Could not load the products. Is the Inventory service running?');
    }
  }

  useEffect(() => void loadProducts(), []);

  const product = products.find((p) => p.id === productId);

  async function submit(event: FormEvent) {
    event.preventDefault();
    if (!product || busy) return;
    const order: NewOrder = {
      deliveryAddress: address,
      // the price the customer sees now; Inventory refuses the order if it has changed
      lines: [{ productId: product.id, name: product.name, quantity, unitPrice: product.price }],
    };
    const sameOrder = JSON.stringify(order);
    if (checkout.current?.order !== sameOrder) {
      checkout.current = { key: crypto.randomUUID(), order: sameOrder };
    }

    setBusy(true);
    setError('');
    try {
      onPlaced(await placeOrder(token, checkout.current.key, order));
      checkout.current = null; // done, so the next order gets a new key
    } catch (e) {
      if (e instanceof ApiError && e.status === 401) return onLoggedOut();
      setError(
        e instanceof ApiError && e.status < 500
          ? e.message
          : 'No answer from the Order service. Press the button again: you will not get two orders.',
      );
    } finally {
      setBusy(false);
    }
  }

  return (
    <section>
      <h2>Place a test order</h2>
      <form className="card place" onSubmit={submit}>
        <label>
          Product
          <select value={productId} onChange={(e) => setProductId(e.target.value)} required>
            {products.map((p) => (
              <option key={p.id} value={p.id}>
                {p.name}, {p.unitSize} ({rupees(p.price)})
              </option>
            ))}
          </select>
        </label>
        <label>
          Quantity
          <select value={quantity} onChange={(e) => setQuantity(Number(e.target.value))}>
            {[1, 2, 3, 4, 5].map((n) => (
              <option key={n}>{n}</option>
            ))}
          </select>
        </label>
        <label className="wide">
          Delivery address
          <input value={address} onChange={(e) => setAddress(e.target.value)} required maxLength={300} />
        </label>
        {error && (
          <p className="error wide" role="alert">
            {error}
          </p>
        )}
        <div className="actions wide">
          <button className="primary" disabled={busy || !product}>
            {product ? `Place order for ${rupees(product.price * quantity)}` : 'Place order'}
          </button>
          <button type="button" onClick={loadProducts}>
            Refresh prices
          </button>
        </div>
      </form>
    </section>
  );
}
