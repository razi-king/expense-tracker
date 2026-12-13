import { useCallback, useEffect, useState } from 'react';
import AppShell, { Banner, Card, btn, input, useToast } from './AppShell';
import { request } from '../lib/api';
import { CATEGORIES, category, money, monthLabel, shiftMonth, thisMonth } from '../lib/format';

const STATUS = {
  OVER: ['Over budget', 'bg-red-500', 'text-red-700'],
  WARNING: ['Almost used up', 'bg-amber-500', 'text-amber-700'],
  AT_RISK: ['On pace to overspend', 'bg-amber-400', 'text-amber-700'],
  ON_TRACK: ['On track', 'bg-emerald-500', 'text-emerald-700'],
};

/** Spent so far, plus where the month will end at today's pace. */
export function BudgetBar({ b, compact = false }) {
  const [label, bar, text] = STATUS[b.status];
  const limit = Number(b.limit);
  const spentW = Math.min(100, (Number(b.spent) / limit) * 100);
  const projW = Math.min(100, (Number(b.projected) / limit) * 100);
  return (
    <div>
      <div className="flex items-baseline justify-between gap-2 text-sm">
        <span className="font-medium text-slate-900">{b.category ? category(b.category).label : 'All budgets'}</span>
        <span className="tabular-nums text-slate-600">{money(b.spent)} <span className="text-slate-400">of {money(b.limit)}</span></span>
      </div>
      <div
        className="relative mt-1.5 h-2 overflow-hidden rounded-full bg-slate-100"
        role="meter" aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.min(100, b.percentUsed)}
        aria-label={`${b.category ? category(b.category).label : 'All budgets'}: ${b.percentUsed}% used`}
      >
        <div className={`absolute inset-y-0 left-0 opacity-25 ${bar}`} style={{ width: `${projW}%` }} />
        <div className={`absolute inset-y-0 left-0 rounded-full ${bar}`} style={{ width: `${spentW}%` }} />
      </div>
      {!compact && (
        <p className="mt-1.5 flex flex-wrap justify-between gap-x-3 text-xs text-slate-500">
          <span className={text}>{label} · {b.percentUsed}% used</span>
          <span>
            heading for {money(b.projected)}
            {b.leftPerDay != null && Number(b.leftPerDay) > 0 && <> · {money(b.leftPerDay)} a day left</>}
          </span>
        </p>
      )}
    </div>
  );
}

export default function Budgets() {
  const [month, setMonth] = useState(thisMonth());
  const [data, setData] = useState(null);
  const [error, setError] = useState('');
  const [cat, setCat] = useState('');
  const [limit, setLimit] = useState('');
  const [toast, setToast] = useToast();

  const load = useCallback(() => request(`/api/budgets?month=${month}`).then(setData).catch((e) => setError(e.message)), [month]);
  useEffect(() => { load(); }, [load]);

  const budgeted = new Set((data?.budgets || []).map((b) => b.category));
  const unbudgeted = CATEGORIES.filter((c) => !budgeted.has(c.id));

  async function save(e) {
    e.preventDefault();
    setError('');
    try {
      await request(`/api/budgets/${cat || unbudgeted[0].id}`, { method: 'PUT', body: { limit: Number(limit) } });
      setLimit('');
      setCat('');
      setToast('Budget saved');
      load();
    } catch (err) {
      setError(err.fields?.limit || err.message);
    }
  }

  return (
    <AppShell active="/budgets">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-semibold text-slate-900">Budgets</h1>
          <p className="mt-1 text-sm text-slate-600">Monthly limits per category. The faint bar shows where you'll land if you keep spending at this month's pace.</p>
        </div>
        <div className="flex items-center gap-2">
          <button onClick={() => setMonth(shiftMonth(month, -1))} className={btn.secondary} aria-label="Previous month">‹</button>
          <span className="min-w-36 text-center font-medium text-slate-900">{monthLabel(month)}</span>
          <button onClick={() => setMonth(shiftMonth(month, 1))} disabled={month === thisMonth()} className={btn.secondary} aria-label="Next month">›</button>
        </div>
      </div>
      {error && <Banner>{error}</Banner>}

      <div className="grid gap-4 lg:grid-cols-3">
        <Card title="Your budgets" className="lg:col-span-2">
          {!data ? (
            <p className="text-sm text-slate-500">Loading…</p>
          ) : data.budgets.length === 0 ? (
            <p className="text-sm text-slate-500">No budgets yet. Set a limit for a category to see how this month is going.</p>
          ) : (
            <ul className="space-y-5">
              {data.total && <li className="border-b border-slate-100 pb-5"><BudgetBar b={data.total} /></li>}
              {data.budgets.map((b) => (
                <li key={b.category} className="group relative">
                  <BudgetBar b={b} />
                  <div className="mt-1 flex gap-1">
                    <button onClick={() => { setCat(b.category); setLimit(String(Number(b.limit))); }} className={btn.ghost}>Change limit</button>
                    <button
                      onClick={async () => {
                        await request(`/api/budgets/${b.category}`, { method: 'DELETE' }).catch((e) => setError(e.message));
                        setToast('Budget removed');
                        load();
                      }}
                      className={btn.danger}
                    >
                      Remove
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card title={cat && budgeted.has(cat) ? `Change ${category(cat).label} limit` : 'Set a budget'}>
          <form onSubmit={save} className="space-y-3">
            <label className="block text-sm text-slate-700">
              Category
              <select value={cat || unbudgeted[0]?.id || ''} onChange={(e) => setCat(e.target.value)} className={`${input} mt-1`}>
                {(cat && budgeted.has(cat) ? [category(cat)] : unbudgeted).map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
              </select>
            </label>
            <label className="block text-sm text-slate-700">
              Monthly limit (₹)
              <input value={limit} onChange={(e) => setLimit(e.target.value)} inputMode="decimal" placeholder="5000" className={`${input} mt-1 tabular-nums`} />
            </label>
            <div className="flex gap-2">
              <button className={btn.primary} disabled={!limit || (!cat && !unbudgeted.length)}>Save budget</button>
              {cat && <button type="button" onClick={() => { setCat(''); setLimit(''); }} className={btn.secondary}>Cancel</button>}
            </div>
          </form>
        </Card>
      </div>
      {toast}
    </AppShell>
  );
}
