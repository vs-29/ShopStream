import { useState, type FormEvent } from 'react';
import { logIn, logInRider, signUp, type Login } from './api';

export function LoginForm({ message, onLogin }: { message: string; onLogin: (login: Login) => void }) {
  const [tab, setTab] = useState<'login' | 'signup' | 'rider'>('login');
  const [error, setError] = useState(message);
  const [busy, setBusy] = useState(false);
  const isNew = tab === 'signup';
  const isRider = tab === 'rider';

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); // do not reload the page
    const form = new FormData(event.currentTarget);
    const field = (name: string) => String(form.get(name));
    setBusy(true);
    setError('');
    try {
      onLogin(
        isNew
          ? await signUp(field('name'), field('email'), field('phone'), field('password'))
          : isRider
            ? await logInRider(field('phone'), field('password'))
            : await logIn(field('email'), field('password')),
      );
    } catch (e) {
      setError(e instanceof Error ? e.message : 'Something went wrong');
      setBusy(false);
    }
  }

  function show(newTab: typeof tab) {
    setTab(newTab);
    setError('');
  }

  return (
    <main className="login">
      <h1>ShopStream</h1>
      <div className="card">
        <div className="tabs">
          <button type="button" aria-pressed={tab === 'login'} onClick={() => show('login')}>
            Log in
          </button>
          <button type="button" aria-pressed={isNew} onClick={() => show('signup')}>
            Sign up
          </button>
          <button type="button" aria-pressed={isRider} onClick={() => show('rider')}>
            Rider
          </button>
        </div>
        <form onSubmit={submit}>
          {isNew && (
            <label>
              Name
              <input name="name" autoComplete="name" required maxLength={100} />
            </label>
          )}
          {!isRider && (
            <label>
              Email
              <input name="email" type="email" autoComplete="email" required />
            </label>
          )}
          {(isNew || isRider) && (
            <label>
              Phone
              <input name="phone" type="tel" autoComplete="tel" required placeholder="10 digits" />
            </label>
          )}
          <label>
            {isRider ? 'PIN' : 'Password'}
            <input
              name="password"
              type="password"
              autoComplete={isNew ? 'new-password' : 'current-password'}
              required
              minLength={isNew ? 8 : undefined}
            />
          </label>
          {error && (
            <p className="error" role="alert">
              {error}
            </p>
          )}
          <button className="primary" disabled={busy}>
            {isNew ? 'Create account' : 'Log in'}
          </button>
        </form>
      </div>
    </main>
  );
}
