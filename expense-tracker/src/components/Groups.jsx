import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import AppShell, { Banner, Card, btn, input, useToast } from './AppShell';
import { request } from '../lib/api';
import { to } from '../lib/paths';
import { dateLabel, rupees, toPaise, today } from '../lib/format';

const TYPES = [
  ['EQUAL', 'Equally'],
  ['EXACT', 'Exact amounts'],
  ['PERCENT', 'Percentages'],
  ['SHARES', 'Shares'],
];

/** Largest-remainder split, the same rule the server uses, for the live preview. */
function previewSplit(total, ids, weights) {
  const sum = ids.reduce((s, id) => s + weights[id], 0);
  if (!sum || total <= 0) return null;
  const base = {}, rem = [];
  let used = 0;
  ids.forEach((id, i) => {
    const exact = (total * weights[id]) / sum;
    base[id] = Math.floor(exact);
    used += base[id];
    rem.push([exact - base[id], i, id]);
  });
  rem.sort((a, b) => b[0] - a[0] || a[1] - b[1]);
  for (let k = 0; k < total - used; k++) base[rem[k][2]] += 1;
  return base;
}

export default function Groups() {
  const id = typeof window !== 'undefined' ? new URLSearchParams(location.search).get('id') : null;
  return <AppShell active="/groups">{id ? <GroupView id={id} /> : <GroupList />}</AppShell>;
}

// ------------------------------------------------------------------ list

function GroupList() {
  const [groups, setGroups] = useState(null);
  const [error, setError] = useState('');
  const [name, setName] = useState('');
  const [code, setCode] = useState('');
  const [busy, setBusy] = useState('');

  useEffect(() => {
    request('/api/groups').then(setGroups).catch((e) => setError(e.message));
  }, []);

  async function go(kind, path, body) {
    setBusy(kind);
    setError('');
    try {
      const g = await request(path, { method: 'POST', body });
      window.location.href = to(`/groups?id=${g.id}`);
    } catch (e) {
      setError(e.message);
      setBusy('');
    }
  }

  return (
    <>
      <div>
        <h1 className="text-xl font-semibold text-slate-900">Groups</h1>
        <p className="mt-1 text-sm text-slate-600">Split trips, flats and dinners. Everyone sees the same balances, and settle-up finds the fewest payments that square everyone.</p>
      </div>
      {error && <Banner>{error}</Banner>}

      <div className="grid gap-4 md:grid-cols-3">
        <Card title="New group">
          <form onSubmit={(e) => { e.preventDefault(); name.trim() && go('create', '/api/groups', { name: name.trim() }); }} className="space-y-3">
            <label className="block text-sm text-slate-700">
              Name
              <input value={name} onChange={(e) => setName(e.target.value)} maxLength={60} placeholder="Goa trip" className={`${input} mt-1`} />
            </label>
            <button className={btn.primary} disabled={!name.trim() || busy}>Create group</button>
          </form>
        </Card>
        <Card title="Join with a code">
          <form onSubmit={(e) => { e.preventDefault(); code.trim() && go('join', '/api/groups/join', { code: code.trim() }); }} className="space-y-3">
            <label className="block text-sm text-slate-700">
              Invite code
              <input value={code} onChange={(e) => setCode(e.target.value.toUpperCase())} placeholder="K7P2QX" className={`${input} mt-1 font-mono tracking-widest`} />
            </label>
            <button className={btn.secondary} disabled={!code.trim() || busy}>Join group</button>
          </form>
        </Card>
        <Card title="See it working">
          <p className="text-sm text-slate-600">A Goa trip for five with seven expenses, using every kind of split.</p>
          <button onClick={() => go('demo', '/api/groups/demo')} className={`${btn.secondary} mt-3`} disabled={busy}>
            {busy === 'demo' ? 'Creating…' : 'Create the demo trip'}
          </button>
        </Card>
      </div>

      <Card title="Your groups">
        {!groups ? (
          <p className="text-sm text-slate-500">Loading…</p>
        ) : groups.length === 0 ? (
          <p className="text-sm text-slate-500">No groups yet. Create one, or join with a code a friend sent you.</p>
        ) : (
          <ul className="-my-2 divide-y divide-slate-100">
            {groups.map((g) => (
              <li key={g.id}>
                <a href={to(`/groups?id=${g.id}`)} className="flex items-center justify-between gap-3 py-3 hover:text-emerald-700">
                  <span>
                    <span className="font-medium text-slate-900">{g.name}</span>
                    <span className="ml-2 text-sm text-slate-500">{g.members} people</span>
                  </span>
                  <Balance paise={g.yourBalancePaise} />
                </a>
              </li>
            ))}
          </ul>
        )}
      </Card>
    </>
  );
}

function Balance({ paise, you = true }) {
  if (paise === 0) return <span className="text-sm text-slate-500">settled up</span>;
  return paise > 0 ? (
    <span className="text-sm font-medium text-emerald-700">{you ? 'you get back' : 'gets back'} {rupees(paise)}</span>
  ) : (
    <span className="text-sm font-medium text-red-600">{you ? 'you owe' : 'owes'} {rupees(-paise)}</span>
  );
}

// ------------------------------------------------------------------ one group

function GroupView({ id }) {
  const [g, setG] = useState(null);
  const [error, setError] = useState('');
  const [editing, setEditing] = useState(null);
  const [guest, setGuest] = useState('');
  const [toast, setToast] = useToast();

  const load = useCallback(() => request(`/api/groups/${id}`).then(setG).catch((e) => setError(e.message)), [id]);
  useEffect(() => { load(); }, [load]);

  async function act(path, opts, message) {
    setError('');
    try {
      setG(await request(path, opts));
      if (message) setToast(message);
      return true;
    } catch (e) {
      setError(e.message);
      if (e.status === 409) load();
      return e.message;
    }
  }

  if (!g) return error ? <Banner>{error}</Banner> : <p className="text-sm text-slate-500">Loading…</p>;
  const name = (mid) => g.members.find((m) => m.id === mid)?.name;
  const maxAbs = Math.max(1, ...g.members.map((m) => Math.abs(m.balancePaise)));

  return (
    <>
      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <a href={to('/groups')} className="text-sm text-slate-500 hover:text-slate-900">← All groups</a>
          <h1 className="mt-1 text-xl font-semibold text-slate-900">{g.name}</h1>
          <p className="mt-1 text-sm text-slate-600">
            {rupees(g.totalSpentPaise)} spent · invite code{' '}
            <button
              onClick={() => navigator.clipboard?.writeText(g.inviteCode).then(() => setToast('Invite code copied'))}
              className="rounded bg-slate-100 px-1.5 py-0.5 font-mono tracking-widest text-slate-900 hover:bg-slate-200"
              title="Copy invite code"
            >
              {g.inviteCode}
            </button>
          </p>
        </div>
        <button onClick={() => setEditing({})} className={btn.primary}>+ Add expense</button>
      </div>
      {error && <Banner>{error}</Banner>}

      <div className="grid gap-4 lg:grid-cols-5">
        <Card title="Balances" className="lg:col-span-2">
          <ul className="space-y-3">
            {g.members.map((m) => (
              <li key={m.id}>
                <div className="flex items-center justify-between text-sm">
                  <span className="font-medium text-slate-900">
                    {m.name}{m.you && <span className="ml-1 text-slate-500">(you)</span>}
                    {m.guest && <span className="ml-1.5 rounded bg-slate-100 px-1.5 py-0.5 text-xs text-slate-500">guest</span>}
                  </span>
                  <Balance paise={m.balancePaise} you={false} />
                </div>
                <div className="mt-1.5 flex h-1.5 overflow-hidden rounded-full bg-slate-100" aria-hidden="true">
                  <div className="flex w-1/2 justify-end">
                    {m.balancePaise < 0 && <div className="rounded-l-full bg-red-400" style={{ width: `${(-m.balancePaise / maxAbs) * 100}%` }} />}
                  </div>
                  <div className="w-1/2">
                    {m.balancePaise > 0 && <div className="h-full rounded-r-full bg-emerald-500" style={{ width: `${(m.balancePaise / maxAbs) * 100}%` }} />}
                  </div>
                </div>
              </li>
            ))}
          </ul>
          <form
            onSubmit={async (e) => {
              e.preventDefault();
              if (guest.trim() && (await act(`/api/groups/${id}/members`, { method: 'POST', body: { name: guest.trim() } }, `${guest.trim()} added`)) === true) setGuest('');
            }}
            className="mt-5 flex gap-2"
          >
            <label className="sr-only" htmlFor="guest">Add someone without an account</label>
            <input id="guest" value={guest} onChange={(e) => setGuest(e.target.value)} maxLength={40} placeholder="Add someone by name" className={input} />
            <button className={btn.secondary} disabled={!guest.trim()}>Add</button>
          </form>
        </Card>

        <Card
          title="Settle up"
          className="lg:col-span-3"
          aside={g.suggestions.length > 0 && g.greedyPayments > g.suggestions.length && (
            <span className="text-xs text-slate-500">
              {g.suggestions.length} payments instead of {g.greedyPayments} with the usual method ·{' '}
              <a href={to('/how-settle-up-works')} className="underline hover:text-slate-900">how?</a>
            </span>
          )}
        >
          {g.suggestions.length === 0 ? (
            <p className="text-sm text-slate-500">Everyone is square. Nothing to pay.</p>
          ) : (
            <ul className="space-y-2">
              {g.suggestions.map((t) => (
                <li key={`${t.from}-${t.to}`} className="flex items-center justify-between gap-3 rounded-lg bg-slate-50 px-3 py-2.5">
                  <span className="text-sm text-slate-700">
                    <b className="font-medium text-slate-900">{t.fromName}</b> pays <b className="font-medium text-slate-900">{t.toName}</b>
                  </span>
                  <span className="flex items-center gap-3">
                    <span className="font-semibold tabular-nums text-slate-900">{rupees(t.amountPaise)}</span>
                    <button
                      onClick={() => act(`/api/groups/${id}/settlements`, { method: 'POST', body: { from: t.from, to: t.to, amountPaise: t.amountPaise } }, 'Payment recorded')}
                      className={btn.ghost}
                    >
                      Mark paid
                    </button>
                  </span>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      <div className="grid gap-4 lg:grid-cols-5">
        <Card title="Expenses" className="lg:col-span-3">
          {g.expenses.length === 0 ? (
            <p className="text-sm text-slate-500">No shared expenses yet.</p>
          ) : (
            <ul className="-my-2 divide-y divide-slate-100">
              {g.expenses.map((e) => (
                <li key={e.id} className="flex items-center gap-3 py-3">
                  <div className="min-w-0 flex-1">
                    <p className="truncate font-medium text-slate-900">{e.title}</p>
                    <p className="truncate text-sm text-slate-500">
                      {e.paidByName} paid · {dateLabel(e.date)} · split {TYPES.find(([t]) => t === e.splitType)[1].toLowerCase()} between {e.shares.length}
                    </p>
                  </div>
                  <span className="font-semibold tabular-nums text-slate-900">{rupees(e.amountPaise)}</span>
                  <button onClick={() => setEditing(e)} className={btn.ghost} aria-label={`Edit ${e.title}`}>Edit</button>
                  <button
                    onClick={() => window.confirm(`Delete "${e.title}"?`) && act(`/api/groups/${id}/expenses/${e.id}`, { method: 'DELETE' }, 'Expense deleted')}
                    className={btn.danger}
                    aria-label={`Delete ${e.title}`}
                  >
                    Delete
                  </button>
                </li>
              ))}
            </ul>
          )}
          {g.settlements.length > 0 && (
            <>
              <h3 className="mt-6 text-sm font-semibold text-slate-900">Payments</h3>
              <ul className="mt-2 space-y-1 text-sm text-slate-600">
                {g.settlements.map((s) => (
                  <li key={s.id}>{s.fromName} paid {s.toName} <span className="tabular-nums">{rupees(s.amountPaise)}</span></li>
                ))}
              </ul>
            </>
          )}
        </Card>
        <Card title="Activity" className="lg:col-span-2">
          <ol className="space-y-2.5 text-sm">
            {g.activity.map((a, i) => (
              <li key={i} className="text-slate-600">
                <span className="font-medium text-slate-900">{a.actor}</span> {a.message}
                <span className="block text-xs text-slate-400">{new Date(a.at).toLocaleString('en-IN', { dateStyle: 'medium', timeStyle: 'short' })}</span>
              </li>
            ))}
          </ol>
        </Card>
      </div>

      {editing && (
        <GroupExpenseDialog
          group={g}
          expense={editing.id ? editing : null}
          name={name}
          onClose={() => setEditing(null)}
          onSave={async (body) => {
            const edit = Boolean(editing.id);
            const ok = await act(
              edit ? `/api/groups/${id}/expenses/${editing.id}` : `/api/groups/${id}/expenses`,
              { method: edit ? 'PUT' : 'POST', body },
              edit ? 'Expense updated' : 'Expense added',
            );
            if (ok === true) setEditing(null);
            return ok;
          }}
        />
      )}
      {toast}
    </>
  );
}

// ------------------------------------------------------------------ add / edit

function GroupExpenseDialog({ group, expense, onClose, onSave }) {
  const ref = useRef(null);
  useEffect(() => { ref.current?.showModal(); }, []);

  const you = group.members.find((m) => m.you)?.id ?? group.members[0].id;
  const [title, setTitle] = useState(expense?.title ?? '');
  const [amount, setAmount] = useState(expense ? String(expense.amountPaise / 100) : '');
  const [paidBy, setPaidBy] = useState(expense?.paidBy ?? you);
  const [date, setDate] = useState(expense?.date ?? today());
  const [type, setType] = useState(expense?.splitType ?? 'EQUAL');
  const [included, setIncluded] = useState(() => new Set(expense ? expense.shares.map((s) => s.memberId) : group.members.map((m) => m.id)));
  const [values, setValues] = useState(() => {
    const v = {};
    expense?.shares.forEach((s) => {
      v[s.memberId] = expense.splitType === 'EXACT' ? String(s.inputValue / 100) : expense.splitType === 'PERCENT' ? String(s.inputValue / 100) : String(s.inputValue);
    });
    return v;
  });
  const [error, setError] = useState('');
  const [saving, setSaving] = useState(false);

  const total = toPaise(amount);
  const ids = group.members.map((m) => m.id).filter((m) => included.has(m));

  // What each person's input means, in the unit the server expects.
  const parsed = useMemo(() => {
    const out = {};
    for (const m of ids) {
      const raw = values[m] ?? '';
      if (type === 'EQUAL') out[m] = 1;
      else if (type === 'EXACT') out[m] = toPaise(raw);
      else if (type === 'PERCENT') out[m] = /^\d+(\.\d{1,2})?$/.test(raw) ? Math.round(Number(raw) * 100) : null;
      else out[m] = /^\d+$/.test(raw) ? Number(raw) : null;
    }
    return out;
  }, [ids.join(), values, type]);

  const filled = ids.every((m) => parsed[m] != null);
  const assigned = ids.reduce((s, m) => s + (parsed[m] || 0), 0);
  let check = null, preview = null;
  if (total && ids.length && filled) {
    if (type === 'EXACT') {
      check = assigned === total ? null : assigned < total ? `${rupees(total - assigned)} left to assign` : `${rupees(assigned - total)} too much`;
      preview = Object.fromEntries(ids.map((m) => [m, parsed[m]]));
    } else if (type === 'PERCENT') {
      check = assigned === 10000 ? null : `Percentages add up to ${assigned / 100}%, not 100%`;
      if (!check) preview = previewSplit(total, ids, parsed);
    } else {
      preview = previewSplit(total, ids, parsed);
      if (!preview) check = 'Give at least one person a share';
    }
  }

  async function submit(e) {
    e.preventDefault();
    setError('');
    if (!title.trim()) return setError('Give the expense a title');
    if (!total) return setError('Enter an amount, like 1249.50');
    if (!ids.length) return setError("Choose who it's split between");
    if (!filled) return setError('Fill in a value for everyone in the split');
    if (check) return setError(check);
    setSaving(true);
    const ok = await onSave({
      title: title.trim(),
      amountPaise: total,
      paidBy,
      splitType: type,
      date,
      shares: ids.map((m) => ({ memberId: m, value: type === 'EQUAL' ? null : parsed[m] })),
      version: expense?.version,
    });
    if (ok !== true) {
      setError(ok);
      setSaving(false);
    }
  }

  const unit = { EXACT: '₹', PERCENT: '%', SHARES: '×' }[type];
  return (
    <dialog ref={ref} onClose={onClose} aria-labelledby="gx-title" className="m-auto w-full max-w-xl rounded-2xl p-0 shadow-2xl backdrop:bg-slate-900/40">
      <form onSubmit={submit} className="space-y-4 p-6" noValidate>
        <div className="flex items-start justify-between">
          <h2 id="gx-title" className="text-lg font-semibold text-slate-900">{expense ? 'Edit shared expense' : 'Add shared expense'}</h2>
          <button type="button" onClick={() => ref.current.close()} className="rounded p-1 text-slate-500 hover:bg-slate-100" aria-label="Close">✕</button>
        </div>
        <div className="grid gap-3 sm:grid-cols-2">
          <label className="block text-sm text-slate-700 sm:col-span-2">
            Title
            <input value={title} onChange={(e) => setTitle(e.target.value)} maxLength={60} className={`${input} mt-1`} autoFocus />
          </label>
          <label className="block text-sm text-slate-700">
            Amount (₹)
            <input value={amount} onChange={(e) => setAmount(e.target.value)} inputMode="decimal" placeholder="0.00" className={`${input} mt-1 tabular-nums`} />
          </label>
          <label className="block text-sm text-slate-700">
            Date
            <input type="date" value={date} max={today()} onChange={(e) => setDate(e.target.value)} className={`${input} mt-1`} />
          </label>
          <label className="block text-sm text-slate-700 sm:col-span-2">
            Paid by
            <select value={paidBy} onChange={(e) => setPaidBy(Number(e.target.value))} className={`${input} mt-1`}>
              {group.members.map((m) => <option key={m.id} value={m.id}>{m.name}{m.you ? ' (you)' : ''}</option>)}
            </select>
          </label>
        </div>

        <fieldset>
          <legend className="text-sm text-slate-700">Split</legend>
          <div role="radiogroup" className="mt-1 grid grid-cols-2 gap-1 rounded-lg bg-slate-100 p-1 text-sm sm:grid-cols-4">
            {TYPES.map(([t, label]) => (
              <button
                key={t}
                type="button"
                role="radio"
                aria-checked={type === t}
                onClick={() => setType(t)}
                className={`rounded-md px-2 py-1.5 font-medium ${type === t ? 'bg-white text-slate-900 shadow-sm' : 'text-slate-600 hover:text-slate-900'}`}
              >
                {label}
              </button>
            ))}
          </div>
          <ul className="mt-3 divide-y divide-slate-100 rounded-lg border border-slate-200">
            {group.members.map((m) => {
              const on = included.has(m.id);
              return (
                <li key={m.id} className="flex items-center gap-3 px-3 py-2">
                  <label className="flex flex-1 items-center gap-2 text-sm text-slate-900">
                    <input
                      type="checkbox"
                      checked={on}
                      onChange={() => setIncluded((s) => { const n = new Set(s); n.has(m.id) ? n.delete(m.id) : n.add(m.id); return n; })}
                      className="h-4 w-4 accent-emerald-600"
                    />
                    {m.name}
                  </label>
                  {type !== 'EQUAL' && on && (
                    <span className="flex items-center gap-1 text-sm text-slate-500">
                      {unit === '₹' && unit}
                      <input
                        aria-label={`${m.name}: ${TYPES.find(([t]) => t === type)[1]}`}
                        value={values[m.id] ?? ''}
                        onChange={(e) => setValues((v) => ({ ...v, [m.id]: e.target.value }))}
                        inputMode="decimal"
                        className="w-20 rounded-md border border-slate-300 px-2 py-1 text-right tabular-nums text-slate-900 outline-none focus:border-emerald-500"
                      />
                      {unit !== '₹' && unit}
                    </span>
                  )}
                  <span className="w-24 text-right text-sm tabular-nums text-slate-600">{on && preview ? rupees(preview[m.id]) : ''}</span>
                </li>
              );
            })}
          </ul>
          {check && <p className="mt-2 text-sm text-amber-700">{check}</p>}
        </fieldset>

        {error && <p role="alert" className="rounded-lg bg-red-50 p-2.5 text-sm text-red-700">{error}</p>}
        <div className="flex justify-end gap-2">
          <button type="button" onClick={() => ref.current.close()} className={btn.secondary}>Cancel</button>
          <button className={btn.primary} disabled={saving}>{saving ? 'Saving…' : expense ? 'Save changes' : 'Add expense'}</button>
        </div>
      </form>
    </dialog>
  );
}
