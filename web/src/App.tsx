import { useState } from 'react';
import type { Login } from './api';
import { LoginForm } from './LoginForm';
import { OrdersPage } from './OrdersPage';
import { RiderPage } from './RiderPage';

// sessionStorage: a refresh keeps you logged in, closing the tab logs you out
const STORAGE_KEY = 'shopstream.login';

function savedLogin(): Login | null {
  const saved = sessionStorage.getItem(STORAGE_KEY);
  return saved ? JSON.parse(saved) : null;
}

export function App() {
  const [login, setLogin] = useState<Login | null>(savedLogin);
  const [message, setMessage] = useState('');

  function start(newLogin: Login) {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify(newLogin));
    setMessage('');
    setLogin(newLogin);
  }

  function end(reason: string) {
    sessionStorage.removeItem(STORAGE_KEY);
    setMessage(reason);
    setLogin(null);
  }

  if (!login) return <LoginForm message={message} onLogin={start} />;

  const Page = login.role === 'RIDER' ? RiderPage : OrdersPage;
  return (
    <Page
      login={login}
      onLogOut={() => end('')}
      onLoggedOut={() => end('Your login has expired. Please log in again.')}
    />
  );
}
