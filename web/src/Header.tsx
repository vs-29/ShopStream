import type { ReactNode } from 'react';

export type LineState = 'connecting' | 'live' | 'dropped';

/** The bar on top: is the page live, who is logged in, and a way out. */
export function Header({ line, onLogOut, children }: { line: LineState; onLogOut: () => void; children: ReactNode }) {
  return (
    <>
      <header>
        <h1>ShopStream</h1>
        <span className={`line ${line}`} role="status">
          {line === 'live' ? 'Live' : line === 'connecting' ? 'Connecting…' : 'Reconnecting…'}
        </span>
        <span className="who">{children}</span>
        <button type="button" onClick={onLogOut}>
          Log out
        </button>
      </header>

      {line === 'dropped' && (
        <p className="banner" role="alert">
          The live connection dropped, so this page may be out of date. Trying again…
        </p>
      )}
    </>
  );
}
