import { useEffect, useState } from 'react';
import type { Offer } from './api';

const TIME_TO_ANSWER = 15_000;

type Props = { offer: Offer; busy: boolean; onAnswer: (answer: 'accept' | 'reject') => void };

/** "Do you want this order?" The countdown is only for show: the server decides whether an answer is in time. */
export function RiderOffer({ offer, busy, onAnswer }: Props) {
  const [end] = useState(() => performance.now() + offer.millisLeft);
  const [left, setLeft] = useState(offer.millisLeft);

  useEffect(() => {
    // We look at the clock each time instead of counting down, because a browser slows down timers in the background.
    const timer = setInterval(() => setLeft(Math.max(0, end - performance.now())), 200);
    return () => clearInterval(timer);
  }, [end]);

  return (
    <section className="card">
      <h2>New order {offer.orderNumber}</h2>
      <dl>
        <dt>Bring to</dt>
        <dd>{offer.dropAddress}</dd>
        <dt>Items</dt>
        <dd>{offer.itemCount}</dd>
      </dl>
      <progress className="countdown" aria-label="Time left to answer" max={TIME_TO_ANSWER} value={left} />
      <p>{left > 0 ? `${Math.ceil(left / 1000)} seconds left` : 'Time is up. The next rider is asked.'}</p>
      <button type="button" className="big primary" disabled={busy || left === 0} onClick={() => onAnswer('accept')}>
        Accept
      </button>
      <button type="button" className="big" disabled={busy || left === 0} onClick={() => onAnswer('reject')}>
        Reject
      </button>
    </section>
  );
}
