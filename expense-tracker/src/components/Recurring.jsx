import { useCallback, useEffect, useState } from 'react';
import AppShell, { Banner, Card, btn, input, useToast } from './AppShell';
import { request } from '../lib/api';
import { CATEGORIES, category, dateLabel, money, today } from '../lib/format';

const FREQ = { WEEKLY: 'Every week', MONTHLY: 'Every month', YEARLY: 'Every year' };
const blank = { title: '', amount: '', category: 'BILLS', frequency: 'MONTHLY', startDate: today() };

export default function Recurring() {
  const [rules, setRules] = useState(null);
  const [form, setForm] = useState(blank);
  const [fields, setFields] = useState({});
  const [error, setError] = useState('');
  const [toast, setToast] = useToast();

  const load = useCallback(() => request('/api/recurring').then(setRules).catch((e) => setError(e.message)), []);
  useEffect(() => { load(); }, [load]);

  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));
  const day = Number(form.startDate.slice(8, 10));

  async function submit(e) {
    e.preventDefault();
    setFields({});
    setError('');
    try {
      await request(form.id ? `/api/recurring/${form.id}` : '/api/recurring', {
        method: form.id ? 'PUT' : 'POST',
        body: { ...form, amount: Number(form.amount), active: form.active ?? true },
      });
      setToast(form.id ? 'Recurring expense updated' : 'Recurring expense added; anything already due is filled in');
      setForm(blank);
      load();
    } catch (err) {
      setFields(err.fields);
      setError(err.message);
    }
  }

  async function toggle(r) {
    await request(`/api/recurring/${r.id}`, { method: 'PUT', body: { ...r, active: !r.active } }).catch((e) => setError(e.message));
    load();
  }

  const monthlyTotal = (rules || []).filter((r) => r.active).reduce((s, r) => {
    const a = Number(r.amount);
    return s + (r.frequency === 'WEEKLY' ? (a * 52) / 12 : r.frequency === 'YEARLY' ? a / 12 : a);
  }, 0);

  return (
    <AppShell active="/recurring">
      <div>
        <h1 className="text-xl font-semibold text-slate-900">Recurring</h1>
        <p className="mt-1 text-sm text-slate-600">Rent, subscriptions and bills are added for you on the day they're due. Start one in the past and every missed date is filled in once.</p>
      </div>
      {error && <Banner>{error}</Banner>}

      <div className="grid gap-4 lg:grid-cols-3">
        <Card title="Your recurring expenses" className="lg:col-span-2" aside={rules?.length > 0 && <span className="text-sm text-slate-500">about {money(monthlyTotal)} a month</span>}>
          {!rules ? (
            <p className="text-sm text-slate-500">Loading…</p>
          ) : rules.length === 0 ? (
            <p className="text-sm text-slate-500">Nothing recurring yet.</p>
          ) : (
            <ul className="-my-2 divide-y divide-slate-100">
              {rules.map((r) => (
                <li key={r.id} className={`flex flex-wrap items-center gap-3 py-3 ${r.active ? '' : 'opacity-60'}`}>
                  <div className="min-w-0 flex-1">
                    <p className="font-medium text-slate-900">{r.title}</p>
                    <p className="text-sm text-slate-500">
                      {category(r.category).label} · {FREQ[r.frequency].toLowerCase()} · {r.active ? `next ${dateLabel(r.nextDue)}` : 'paused'}
                    </p>
                  </div>
                  <span className="font-semibold tabular-nums text-slate-900">{money(r.amount)}</span>
                  <button onClick={() => setForm({ ...r, amount: String(Number(r.amount)) })} className={btn.ghost}>Edit</button>
                  <button onClick={() => toggle(r)} className={btn.ghost}>{r.active ? 'Pause' : 'Resume'}</button>
                  <button
                    onClick={async () => {
                      if (!window.confirm(`Stop "${r.title}"? Expenses already added stay.`)) return;
                      await request(`/api/recurring/${r.id}`, { method: 'DELETE' }).catch((e) => setError(e.message));
                      load();
                    }}
                    className={btn.danger}
                  >
                    Delete
                  </button>
                </li>
              ))}
            </ul>
          )}
        </Card>

        <Card title={form.id ? 'Edit recurring expense' : 'Add recurring expense'}>
          <form onSubmit={submit} className="space-y-3" noValidate>
            {[['title', 'Title', 'text', 'Rent'], ['amount', 'Amount (₹)', 'text', '18000']].map(([k, label, type, ph]) => (
              <label key={k} className="block text-sm text-slate-700">
                {label}
                <input type={type} value={form[k]} onChange={set(k)} placeholder={ph} inputMode={k === 'amount' ? 'decimal' : undefined} className={`${input} mt-1`} />
                {fields?.[k] && <span className="mt-1 block text-red-600">{fields[k]}</span>}
              </label>
            ))}
            <label className="block text-sm text-slate-700">
              Category
              <select value={form.category} onChange={set('category')} className={`${input} mt-1`}>
                {CATEGORIES.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
              </select>
            </label>
            <div className="grid grid-cols-2 gap-3">
              <label className="block text-sm text-slate-700">
                How often
                <select value={form.frequency} onChange={set('frequency')} className={`${input} mt-1`}>
                  {Object.entries(FREQ).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
                </select>
              </label>
              <label className="block text-sm text-slate-700">
                First date
                <input type="date" value={form.startDate} onChange={set('startDate')} className={`${input} mt-1`} />
              </label>
            </div>
            {form.frequency === 'MONTHLY' && day > 28 && (
              <p className="text-xs text-slate-500">In shorter months this lands on the last day.</p>
            )}
            <div className="flex gap-2">
              <button className={btn.primary}>{form.id ? 'Save changes' : 'Add'}</button>
              {form.id && <button type="button" onClick={() => setForm(blank)} className={btn.secondary}>Cancel</button>}
            </div>
          </form>
        </Card>
      </div>
      {toast}
    </AppShell>
  );
}
