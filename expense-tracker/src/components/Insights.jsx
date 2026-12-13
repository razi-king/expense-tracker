import { useEffect, useState } from 'react';
import { Bar, BarChart, Cell, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts';
import AppShell, { Banner, Card, btn } from './AppShell';
import { request } from '../lib/api';
import { category, money, moneyShort, monthLabel, shiftMonth, thisMonth } from '../lib/format';

const DAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];

export default function Insights() {
  const [month, setMonth] = useState(thisMonth());
  const [data, setData] = useState(null);
  const [error, setError] = useState('');

  useEffect(() => {
    setData(null);
    request(`/api/insights?month=${month}`).then(setData).catch((e) => setError(e.message));
  }, [month]);

  const week = (data?.byWeekday || []).map((v, i) => ({ day: DAYS[i], total: Number(v) }));
  const peak = Math.max(...week.map((w) => w.total), 0);

  return (
    <AppShell active="/insights">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <h1 className="text-xl font-semibold text-slate-900">Insights</h1>
          <p className="mt-1 text-sm text-slate-600">Compared with your own last six months, not with averages from anyone else.</p>
        </div>
        <div className="flex items-center gap-2">
          <button onClick={() => setMonth(shiftMonth(month, -1))} className={btn.secondary} aria-label="Previous month">‹</button>
          <span className="min-w-36 text-center font-medium text-slate-900">{monthLabel(month)}</span>
          <button onClick={() => setMonth(shiftMonth(month, 1))} disabled={month === thisMonth()} className={btn.secondary} aria-label="Next month">›</button>
        </div>
      </div>
      {error && <Banner>{error}</Banner>}
      {!data ? (
        !error && <p className="text-sm text-slate-500">Loading…</p>
      ) : (
        <>
          {data.highlights.length > 0 && (
            <ul className="grid gap-3 md:grid-cols-3">
              {data.highlights.map((h) => (
                <li key={h} className="rounded-xl border border-emerald-100 bg-emerald-50/60 p-4 text-sm text-slate-800">{h}</li>
              ))}
            </ul>
          )}

          <div className="grid gap-4 lg:grid-cols-5">
            <Card title="By category" className="lg:col-span-3">
              {data.categories.length === 0 ? (
                <p className="text-sm text-slate-500">No spending this month or last.</p>
              ) : (
                <table className="w-full text-sm">
                  <thead className="text-left text-xs text-slate-500">
                    <tr>
                      <th className="pb-2 font-medium">Category</th>
                      <th className="pb-2 text-right font-medium">This month</th>
                      <th className="pb-2 text-right font-medium">Last month</th>
                      <th className="pb-2 text-right font-medium">Change</th>
                      <th className="pb-2 text-right font-medium">Usual</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-50">
                    {data.categories.map((c) => (
                      <tr key={c.category}>
                        <td className="py-2">
                          <span className="flex items-center gap-2">
                            <i className="h-2.5 w-2.5 rounded-full" style={{ background: category(c.category).color }} />
                            {category(c.category).label}
                            {c.unusual && <span className="rounded bg-amber-50 px-1.5 py-0.5 text-xs text-amber-700">unusual</span>}
                          </span>
                        </td>
                        <td className="py-2 text-right tabular-nums text-slate-900">{money(c.thisMonth)}</td>
                        <td className="py-2 text-right tabular-nums text-slate-500">{money(c.lastMonth)}</td>
                        <td className={`py-2 text-right tabular-nums ${c.changePercent > 0 ? 'text-red-600' : c.changePercent < 0 ? 'text-emerald-700' : 'text-slate-400'}`}>
                          {c.changePercent == null ? 'new' : `${c.changePercent > 0 ? '+' : ''}${c.changePercent}%`}
                        </td>
                        <td className="py-2 text-right tabular-nums text-slate-500">{Number(c.sixMonthAverage) ? money(c.sixMonthAverage) : '—'}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              )}
            </Card>

            <div className="space-y-4 lg:col-span-2">
              <Card title="Top merchants">
                {data.topMerchants.length === 0 ? (
                  <p className="text-sm text-slate-500">Nothing yet.</p>
                ) : (
                  <ol className="space-y-2 text-sm">
                    {data.topMerchants.map((m) => (
                      <li key={m.title} className="flex justify-between gap-3">
                        <span className="truncate text-slate-900">{m.title} <span className="text-slate-400">×{m.count}</span></span>
                        <span className="tabular-nums text-slate-700">{money(m.total)}</span>
                      </li>
                    ))}
                  </ol>
                )}
              </Card>
              <Card title="Recurring share">
                <p className="text-2xl font-semibold tabular-nums text-slate-900">{data.recurringPercent}%</p>
                <p className="text-sm text-slate-500">of this month's spending was fixed costs added automatically.</p>
              </Card>
            </div>
          </div>

          <Card title="Spending by weekday" aside={<span className="text-xs text-slate-500">last 90 days</span>}>
            <div className="h-48">
              <ResponsiveContainer>
                <BarChart data={week} margin={{ left: -8 }}>
                  <XAxis dataKey="day" tickLine={false} axisLine={false} fontSize={12} />
                  <YAxis tickFormatter={moneyShort} tickLine={false} axisLine={false} fontSize={12} width={64} />
                  <Tooltip formatter={(v) => money(v)} cursor={{ fill: '#f1f5f9' }} />
                  <Bar dataKey="total" radius={[6, 6, 0, 0]}>
                    {week.map((w) => <Cell key={w.day} fill={w.total === peak && peak > 0 ? '#059669' : '#a7f3d0'} />)}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          </Card>
        </>
      )}
    </AppShell>
  );
}
