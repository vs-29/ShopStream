import { useEffect, useState, type FormEvent } from 'react';
import {
  ApiError,
  changeStock,
  createProduct,
  readCategories,
  readProducts,
  type Category,
  type Product,
} from './api';
import { rupees } from './orders';
import { useAction } from './useAction';

type Props = { token: string; onLoggedOut: () => void };

const text = (form: HTMLFormElement, name: string) => String(new FormData(form).get(name)).trim();

/** Where an admin fills the store: new products, and more or less stock for the ones we have. */
export function StorePanel({ token, onLoggedOut }: Props) {
  const { busy, error, run } = useAction(onLoggedOut);
  const [products, setProducts] = useState<Product[]>([]);
  const [categories, setCategories] = useState<Category[]>([]);
  const [loaded, setLoaded] = useState(false);
  const [done, setDone] = useState('');

  async function load() {
    const [allProducts, allCategories] = await Promise.all([readProducts(), readCategories()]);
    setProducts(allProducts);
    setCategories(allCategories);
    setLoaded(true);
  }

  useEffect(() => void run(load), []);

  /** Does the work and then reads the store again, also after an error: the list shows what was really saved. */
  const change = (work: () => Promise<string>) =>
    run(async () => {
      setDone('');
      try {
        setDone(await work());
      } finally {
        await load().catch(() => {});
      }
    });

  function submitStock(event: FormEvent<HTMLFormElement>, product: Product) {
    event.preventDefault();
    const form = event.currentTarget;
    const amount = Number(text(form, 'amount'));
    // the form has two buttons; the browser tells us which one was pressed
    const reduce = (event.nativeEvent as SubmitEvent).submitter?.getAttribute('value') === 'reduce';
    void change(async () => {
      await changeStock(token, product.id, reduce ? -amount : amount);
      form.reset();
      return `${reduce ? 'Took away' : 'Added'} ${amount} × ${product.name}.`;
    });
  }

  function submitProduct(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    const form = event.currentTarget;
    const name = text(form, 'name');
    const amount = Number(text(form, 'amount'));
    void change(async () => {
      const product = await createProduct(token, {
        name,
        unitSize: text(form, 'unitSize'),
        categoryId: Number(text(form, 'categoryId')),
        price: Math.round(Number(text(form, 'price')) * 100), // the services count in paise
      });
      form.reset();
      if (amount > 0) {
        try {
          await changeStock(token, product.id, amount);
        } catch (e) {
          if (e instanceof ApiError && e.status === 401) throw e;
          throw new ApiError(0, `${name} is in the store, but its stock was not added. Add the stock in the list.`);
        }
      }
      return `${name} is in the store, with ${amount} in stock.`;
    });
  }

  return (
    <section>
      <h2>Store</h2>
      <div className="card">
        {loaded && products.length === 0 && <p className="small">The store is empty. Add the first item below.</p>}
        <ul className="rows long">
          {products.map((product) => {
            const quantity = product.availableQty;
            return (
              <li key={product.id}>
                <span>
                  {product.name}, {product.unitSize} ({rupees(product.price)})
                </span>
                <span className={`status ${quantity === 0 ? 'CANCELLED' : ''}`}>
                  {quantity === 0 ? 'Out of stock' : `${quantity} in stock`}
                </span>
                <form className="change-stock" onSubmit={(e) => submitStock(e, product)}>
                  <input
                    name="amount"
                    type="number"
                    required
                    min={1}
                    max={10000}
                    placeholder="Amount"
                    aria-label={`How many ${product.name}, ${product.unitSize} to add or take away`}
                  />
                  <button disabled={busy} aria-label={`Add stock of ${product.name}, ${product.unitSize}`}>
                    Add
                  </button>
                  <button
                    value="reduce"
                    disabled={busy || quantity === 0}
                    aria-label={`Reduce stock of ${product.name}, ${product.unitSize}`}
                  >
                    Reduce
                  </button>
                </form>
              </li>
            );
          })}
        </ul>
        <button type="button" disabled={busy} onClick={() => run(load)}>
          Refresh stock
        </button>
        <div className="result">
          {done && !error && <p className="small" role="status">{done}</p>}
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
        </div>

        <h3 className="form-title">New item</h3>
        <form className="new-item" onSubmit={submitProduct}>
          <label>
            Name
            <input name="name" required maxLength={200} pattern=".*\S.*" placeholder="Orange Juice" />
          </label>
          <label>
            Size
            <input name="unitSize" required maxLength={50} pattern=".*\S.*" placeholder="1 l" />
          </label>
          <label>
            Category
            <select name="categoryId" required>
              {categories.map((category) => (
                <option key={category.id} value={category.id}>
                  {category.name}
                </option>
              ))}
            </select>
          </label>
          <label>
            Price in ₹
            <input name="price" type="number" required min={0.01} max={1000000} step={0.01} />
          </label>
          <label>
            Stock
            <input name="amount" type="number" required min={0} max={10000} defaultValue={10} />
          </label>
          <button className="primary" disabled={busy || categories.length === 0}>
            Add item
          </button>
        </form>
      </div>
    </section>
  );
}
