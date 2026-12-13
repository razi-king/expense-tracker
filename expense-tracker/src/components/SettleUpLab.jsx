import { useMemo, useState } from 'react';
import { session } from '../lib/api';
import { to } from '../lib/paths';

/**
 * A browser copy of the server's settle-up (SettleUp.java), small enough to read.
 *
 * Every payment can at best clear one person, and inside a group whose balances sum
 * to zero, k people always need k − 1 payments. So the fewest payments overall is
 * n − (the most disjoint zero-sum groups the people can be split into), found by a
 * dynamic program over subsets: dp[mask] = max over i of dp[mask − i], plus one if
 * mask itself sums to zero.
 */
function optimal(balances) {
  const people = balances.map((b, i) => [i, b]).filter(([, b]) => b !== 0);
  const n = people.length;
  if (!n) return [];
  const full = (1 << n) - 1;
  const sum = new Array(full + 1).fill(0);
  const dp = new Array(full + 1).fill(0);
  for (let mask = 1; mask <= full; mask++) {
    const low = 31 - Math.clz32(mask & -mask);
    sum[mask] = sum[mask & (mask - 1)] + people[low][1];
    let best = 0;
    for (let i = 0; i < n; i++) if (mask & (1 << i)) best = Math.max(best, dp[mask ^ (1 << i)]);
    dp[mask] = best + (sum[mask] === 0 ? 1 : 0);
  }
  // Walk back to recover the removal order; every zero prefix sum closes a group.
  const order = [];
  for (let mask = full; mask; ) {
    for (let i = 0; i < n; i++) {
      const bit = 1 << i;
      if (mask & bit && dp[mask ^ bit] + (sum[mask] === 0 ? 1 : 0) === dp[mask]) {
        order.push(i);
        mask ^= bit;
        break;
      }
    }
  }
  const transfers = [];
  let group = [], running = 0;
  for (const i of order.reverse()) {
    group.push(people[i]);
    running += people[i][1];
    if (running === 0) {
      transfers.push(...greedy(group));
      group = [];
    }
  }
  return transfers;
}

/** The usual method: largest debtor pays largest creditor, repeat. */
function greedy(people) {
  const bal = people.map(([i, b]) => [i, b]);
  const out = [];
  for (;;) {
    bal.sort((a, b) => a[1] - b[1]);
    const debtor = bal[0], creditor = bal[bal.length - 1];
    if (!debtor || debtor[1] >= 0) return out;
    const amount = Math.min(-debtor[1], creditor[1]);
    out.push({ from: debtor[0], to: creditor[0], amount });
    debtor[1] += amount;
    creditor[1] -= amount;
  }
}

const NAMES = ['Aarav', 'Diya', 'Kabir', 'Meera', 'Rohan', 'Sana', 'Vikram', 'Zoya'];
const PRESET = [-400, 300, 200, -500, 400];

function randomCase(n) {
  // Keep drawing until the optimiser beats greedy, which is the interesting case.
  for (let tries = 0; tries < 500; tries++) {
    const b = Array.from({ length: n - 1 }, () => (Math.floor(Math.random() * 13) - 6) * 100);
    b.push(-b.reduce((s, x) => s + x, 0));
    if (Math.abs(b[n - 1]) > 1500 || b.some((x) => x === 0)) continue;
    const people = b.map((x, i) => [i, x]);
    if (optimal(b).length < greedy(people).length) return b;
  }
  return PRESET;
}

function Diagram({ balances, transfers, label }) {
  const n = balances.length, R = 120, C = 160;
  const pos = balances.map((_, i) => {
    const a = (i / n) * 2 * Math.PI - Math.PI / 2;
    return [C + R * Math.cos(a), C + R * Math.sin(a)];
  });
  return (
    <figure className="rounded-xl border border-slate-200 bg-white p-4">
      <figcaption className="flex items-baseline justify-between">
        <span className="font-semibold text-slate-900">{label}</span>
        <span className="text-sm text-slate-500">{transfers.length} payment{transfers.length === 1 ? '' : 's'}</span>
      </figcaption>
      <svg viewBox="0 0 320 320" className="mx-auto mt-2 w-full max-w-xs" role="img" aria-label={`${label}: ${transfers.map((t) => `${NAMES[t.from]} pays ${NAMES[t.to]} ₹${t.amount}`).join(', ')}`}>
        <defs>
          <marker id={`arrow-${label}`} viewBox="0 0 10 10" refX="9" refY="5" markerWidth="7" markerHeight="7" orient="auto-start-reverse">
            <path d="M0 0L10 5L0 10z" fill="#475569" />
          </marker>
        </defs>
        {transfers.map((t, k) => {
          const [x1, y1] = pos[t.from], [x2, y2] = pos[t.to];
          const dx = x2 - x1, dy = y2 - y1, len = Math.hypot(dx, dy) || 1;
          const sx = x1 + (dx / len) * 26, sy = y1 + (dy / len) * 26, ex = x2 - (dx / len) * 28, ey = y2 - (dy / len) * 28;
          return (
            <g key={k}>
              <line x1={sx} y1={sy} x2={ex} y2={ey} stroke="#475569" strokeWidth="1.5" markerEnd={`url(#arrow-${label})`} />
              <text x={(sx + ex) / 2} y={(sy + ey) / 2 - 5} textAnchor="middle" fontSize="11" fill="#0f172a" paintOrder="stroke" stroke="#fff" strokeWidth="4">₹{t.amount}</text>
            </g>
          );
        })}
        {balances.map((b, i) => (
          <g key={i}>
            <circle cx={pos[i][0]} cy={pos[i][1]} r="22" fill={b < 0 ? '#fef2f2' : b > 0 ? '#ecfdf5' : '#f8fafc'} stroke={b < 0 ? '#f87171' : b > 0 ? '#34d399' : '#cbd5e1'} />
            <text x={pos[i][0]} y={pos[i][1] - 1} textAnchor="middle" fontSize="10" fontWeight="600" fill="#0f172a">{NAMES[i]}</text>
            <text x={pos[i][0]} y={pos[i][1] + 11} textAnchor="middle" fontSize="9" fill={b < 0 ? '#b91c1c' : '#047857'}>{b > 0 ? '+' : ''}{b}</text>
          </g>
        ))}
      </svg>
    </figure>
  );
}

export default function SettleUpLab() {
  const [balances, setBalances] = useState(PRESET);
  const [draft, setDraft] = useState(PRESET.map(String));
  const opt = useMemo(() => optimal(balances), [balances]);
  const usual = useMemo(() => greedy(balances.map((b, i) => [i, b])), [balances]);

  const parsed = draft.map((d) => (/^-?\d+$/.test(d.trim()) ? Number(d) : null));
  const draftSum = parsed.reduce((s, x) => s + (x ?? 0), 0);
  const draftOk = parsed.every((x) => x !== null) && draftSum === 0;
  const apply = (b) => { setBalances(b); setDraft(b.map(String)); };

  return (
    <main className="min-h-screen bg-slate-50">
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-5xl items-center justify-between px-4 py-3 sm:px-6">
          <a href={to('/')} className="flex items-center gap-2">
            <span className="grid h-8 w-8 place-items-center rounded-lg bg-emerald-600 font-bold text-white">₹</span>
            <span className="font-semibold text-slate-900">Expense Tracker</span>
          </a>
          <a href={to(session.token() ? '/groups' : '/login')} className="text-sm font-medium text-emerald-700 hover:underline">
            {session.token() ? 'Back to your groups' : 'Try it with your own group'}
          </a>
        </div>
      </header>

      <article className="mx-auto max-w-5xl space-y-8 px-4 py-10 sm:px-6">
        <div className="max-w-2xl">
          <h1 className="text-3xl font-semibold tracking-tight text-slate-900">Settling a group in the fewest payments</h1>
          <p className="mt-3 text-slate-600">
            After a trip, everyone has a balance: positive if the group owes them, negative if they owe the group.
            The common method pairs the biggest debtor with the biggest creditor until everyone is square. It's simple,
            but it often asks for one payment more than needed.
          </p>
        </div>

        <div className="grid gap-4 md:grid-cols-2">
          <Diagram balances={balances} transfers={usual} label="Usual method" />
          <Diagram balances={balances} transfers={opt} label="This app" />
        </div>

        <section className="rounded-xl border border-slate-200 bg-white p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <h2 className="font-semibold text-slate-900">Try your own balances</h2>
            <div className="flex gap-2">
              {[5, 6, 7].map((n) => (
                <button key={n} onClick={() => apply(randomCase(n))} className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm font-medium text-slate-700 hover:bg-slate-100">
                  Random {n} people
                </button>
              ))}
            </div>
          </div>
          <div className="mt-4 flex flex-wrap items-end gap-3">
            {draft.map((d, i) => (
              <label key={i} className="text-sm text-slate-700">
                {NAMES[i]}
                <input
                  value={d}
                  onChange={(e) => setDraft((ds) => ds.map((x, j) => (j === i ? e.target.value : x)))}
                  inputMode="numeric"
                  className="mt-1 block w-24 rounded-lg border border-slate-300 px-2.5 py-1.5 tabular-nums outline-none focus:border-emerald-500 focus:ring-2 focus:ring-emerald-500/30"
                />
              </label>
            ))}
            {draft.length < 8 && <button onClick={() => setDraft((d) => [...d, '0'])} className="rounded-lg px-3 py-1.5 text-sm text-slate-600 hover:bg-slate-100">+ person</button>}
            {draft.length > 2 && <button onClick={() => setDraft((d) => d.slice(0, -1))} className="rounded-lg px-3 py-1.5 text-sm text-slate-600 hover:bg-slate-100">− person</button>}
            <button onClick={() => apply(parsed)} disabled={!draftOk} className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-semibold text-white hover:bg-emerald-700 disabled:opacity-40">
              Settle
            </button>
          </div>
          <p className={`mt-2 text-sm ${draftOk ? 'text-slate-500' : 'text-amber-700'}`}>
            {parsed.some((x) => x === null) ? 'Use whole rupees, like 300 or -450.' : draftOk ? 'Balances sum to zero.' : `Balances must sum to zero (they sum to ${draftSum}).`}
          </p>
        </section>

        <section className="grid gap-6 md:grid-cols-2">
          <div className="space-y-3 text-slate-700">
            <h2 className="text-lg font-semibold text-slate-900">Why it works</h2>
            <p>A payment can fully clear at most one person. So if the people can be split into groups that each sum to zero, every group of <i>k</i> people can settle among themselves in <i>k − 1</i> payments, and nobody can do better.</p>
            <p>The fewest payments overall is the number of people minus the largest number of zero-sum groups. In the starting example, Aarav (−400) and Rohan (+400) cancel out, and so do Diya, Kabir and Meera (300 + 200 − 500). Two groups among five people: 5 − 2 = 3 payments. Greedy never looks for those groups, so it needs 4.</p>
          </div>
          <div className="space-y-3 text-slate-700">
            <h2 className="text-lg font-semibold text-slate-900">How the server does it</h2>
            <p>The search runs over every subset of people with a bitmask dynamic program: about 2<sup>n</sup>·n steps, which is instant up to 18 people. Bigger groups fall back to the greedy method.</p>
            <p>It's tested against brute force on thousands of random groups, and it never needs more payments than greedy. Amounts are kept in whole paise end to end, so ₹100 split three ways is exactly 33.34 + 33.33 + 33.33.</p>
          </div>
        </section>
      </article>
    </main>
  );
}
