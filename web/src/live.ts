// Keeps a line open to a service and calls again whenever it drops.
// The browser has EventSource for this, but it cannot send our login token in a header, so we read the line ourselves.
type Listener = {
  /** The line is open. Load everything now: anything that changed while we were away is in there. */
  onConnected: () => Promise<void>;
  /** Something happened. For an order, data is the whole order. */
  onMessage: (data: string) => void;
  onDropped: () => void;
  onLoggedOut: () => void;
};

// The service says "still here" every 10 seconds. 25 seconds of silence means the line is dead.
const SILENCE_MS = 25_000;
const LONGEST_WAIT_MS = 10_000;

/** Starts listening to a stream, such as /api/orders/stream. Call the function it returns to stop. */
export function follow(path: string, token: string, listener: Listener): () => void {
  let stopped = false;
  let line = new AbortController();

  async function listen() {
    let wait = 1000;
    while (!stopped) {
      line = new AbortController();
      let silence = setTimeout(() => line.abort(), SILENCE_MS);
      try {
        const answer = await fetch(path, {
          headers: { Authorization: `Bearer ${token}` },
          signal: line.signal,
        });
        if (answer.status === 401) {
          if (!stopped) listener.onLoggedOut(); // the token is only valid for 60 minutes, or 12 hours for a rider
          return;
        }
        if (!answer.ok || !answer.body) throw new Error(`The line did not open (${answer.status})`);

        const reader = answer.body.pipeThrough(new TextDecoderStream()).getReader();
        let text = '';
        while (true) {
          const { done, value } = await reader.read();
          if (done || stopped) break;
          clearTimeout(silence);
          silence = setTimeout(() => line.abort(), SILENCE_MS);

          // an empty line ends each message; the last piece may still be incomplete
          const messages = (text + value).split('\n\n');
          text = messages.pop()!;
          for (const message of messages) {
            const { name, data } = parse(message);
            if (name === 'connected') {
              await listener.onConnected();
              wait = 1000;
            } else if (name && !stopped) {
              listener.onMessage(data);
            }
          }
        }
      } catch {
        // no connection, or the line went silent: try again below
      } finally {
        clearTimeout(silence);
        line.abort();
      }
      if (stopped) return;
      listener.onDropped();
      await new Promise((resolve) => setTimeout(resolve, wait));
      wait = Math.min(wait * 2, LONGEST_WAIT_MS);
    }
  }

  void listen();
  return () => {
    stopped = true;
    line.abort();
  };
}

/** One message looks like "event:order" and "data:{...}", each on its own line. */
function parse(message: string) {
  const lines = message.split('\n');
  const read = (field: string) =>
    lines
      .filter((l) => l.startsWith(`${field}:`))
      .map((l) => l.slice(field.length + 1).trim())
      .join('\n');
  return { name: read('event'), data: read('data') };
}
