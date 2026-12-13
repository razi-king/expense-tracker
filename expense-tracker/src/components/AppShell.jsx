import { useEffect, useState } from 'react';
import { session } from '../lib/api';
import { to } from '../lib/paths';

const NAV = [
  ['/dashboard', 'Overview'],
  ['/groups', 'Groups'],
  ['/budgets', 'Budgets'],
  ['/recurring', 'Recurring'],
  ['/import', 'Import'],
  ['/insights', 'Insights'],
];

/** Signed-in chrome: logo, section tabs and account. Redirects to login without a token. */
export default function AppShell({ active, children }) {
  const [user, setUser] = useState(null);
  useEffect(() => {
    if (!session.token()) window.location.replace(to('/login'));
    else setUser(session.user());
  }, []);
  if (!user) return null;

  const isDemo = user.name?.startsWith('demo_');
  return (
    <div className="min-h-screen bg-slate-50">
      <header className="sticky top-0 z-20 border-b border-slate-200 bg-white/95 backdrop-blur">
        <div className="mx-auto flex max-w-6xl items-center justify-between gap-4 px-4 pt-3 sm:px-6">
          <a href={to('/dashboard')} className="flex items-center gap-2">
            <span className="grid h-8 w-8 place-items-center rounded-lg bg-emerald-600 font-bold text-white">₹</span>
            <span className="font-semibold text-slate-900">Expense Tracker</span>
          </a>
          <div className="flex items-center gap-3 text-sm">
            <a href={to('/how-settle-up-works')} className="hidden text-slate-600 hover:text-slate-900 md:inline">How settle-up works</a>
            <span className="hidden text-slate-500 sm:inline">{isDemo ? 'Demo account' : user.name}</span>
            <button
              onClick={() => { session.clear(); window.location.href = to('/login'); }}
              className="rounded-lg px-3 py-1.5 font-medium text-slate-700 hover:bg-slate-100"
            >
              Log out
            </button>
          </div>
        </div>
        <nav aria-label="Sections" className="mx-auto max-w-6xl overflow-x-auto px-2 sm:px-4">
          <ul className="flex gap-1 text-sm">
            {NAV.map(([href, label]) => (
              <li key={href}>
                <a
                  href={to(href)}
                  aria-current={active === href ? 'page' : undefined}
                  className={`block whitespace-nowrap border-b-2 px-3 py-2.5 font-medium transition-colors ${
                    active === href ? 'border-emerald-600 text-emerald-700' : 'border-transparent text-slate-600 hover:text-slate-900'
                  }`}
                >
                  {label}
                </a>
              </li>
            ))}
          </ul>
        </nav>
      </header>
      <main className="mx-auto max-w-6xl space-y-6 px-4 py-8 sm:px-6">{children}</main>
    </div>
  );
}

/** Small shared pieces used across pages. */
export function Banner({ kind = 'error', children, action }) {
  const tone = kind === 'error' ? 'border-red-200 bg-red-50 text-red-700' : 'border-amber-200 bg-amber-50 text-amber-800';
  return (
    <div role={kind === 'error' ? 'alert' : 'status'} className={`flex items-center justify-between gap-3 rounded-lg border p-3 text-sm ${tone}`}>
      <span>{children}</span>
      {action}
    </div>
  );
}

export function Card({ title, aside, children, className = '' }) {
  return (
    <section className={`min-w-0 rounded-xl border border-slate-200 bg-white ${className}`}>
      {(title || aside) && (
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-100 px-5 py-3.5">
          {title && <h2 className="font-semibold text-slate-900">{title}</h2>}
          {aside}
        </div>
      )}
      <div className="p-5">{children}</div>
    </section>
  );
}

export function useToast() {
  const [toast, setToast] = useState('');
  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(''), 3000);
    return () => clearTimeout(t);
  }, [toast]);
  const node = toast ? (
    <div role="status" className="fixed bottom-6 left-1/2 z-50 -translate-x-1/2 rounded-lg bg-slate-900 px-4 py-2 text-sm text-white shadow-lg">{toast}</div>
  ) : null;
  return [node, setToast];
}

export const btn = {
  primary: 'rounded-lg bg-emerald-600 px-4 py-2 font-semibold text-white shadow-sm hover:bg-emerald-700 disabled:opacity-50',
  secondary: 'rounded-lg border border-slate-300 bg-white px-3.5 py-2 font-medium text-slate-700 hover:bg-slate-100 disabled:opacity-50',
  ghost: 'rounded-md px-2 py-1 text-sm text-slate-600 hover:bg-slate-100',
  danger: 'rounded-md px-2 py-1 text-sm text-red-600 hover:bg-red-50',
};
export const input =
  'w-full rounded-lg border border-slate-300 bg-white px-3 py-2 text-slate-900 outline-none focus:border-emerald-500 focus:ring-2 focus:ring-emerald-500/30';
