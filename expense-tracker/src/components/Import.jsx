import { useState } from 'react';
import AppShell, { Banner, Card, btn, input } from './AppShell';
import { request } from '../lib/api';
import { to } from '../lib/paths';
import { CATEGORIES, dateLabel, money } from '../lib/format';

const SAMPLE = `Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
${['02', '03', '03', '05', '06', '07'].map((d, i) => [
  `${d}/MM/YYYY`,
  ['UPI/412345678901/SWIGGY/swiggy@icici/Pay', 'POS 4XXXXX1234 UBER INDIA SYSTEMS', 'UPI/412345678902/CHAAYOS/chaayos@hdfc/Pay',
    'NEFT CR-SALARY ACME PVT LTD', 'ACH D- AIRTEL BROADBAND', 'UPI/412345678903/ZEPTO/zepto@ybl/Groceries'][i],
  `REF${i}`, `${d}/MM/YYYY`, ['"1,249.00"', '312.50', '180.00', '', '999.00', '"1,860.00"'][i], i === 3 ? '"95,000.00"' : '', '',
].join(',')).join('\n')}`;

const BADGE = {
  NEW: ['New', 'bg-emerald-50 text-emerald-700'],
  DUPLICATE: ['Already imported', 'bg-slate-100 text-slate-600'],
  POSSIBLE_DUPLICATE: ['Possible duplicate', 'bg-amber-50 text-amber-700'],
  ERROR: ["Can't read", 'bg-red-50 text-red-700'],
};

export default function Import() {
  const [csv, setCsv] = useState('');
  const [preview, setPreview] = useState(null);
  const [rows, setRows] = useState([]);
  const [error, setError] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState(null);

  async function readFile(file) {
    if (!file) return;
    if (file.size > 2_000_000) return setError('That file is over 2 MB. Export a shorter date range.');
    setCsv(await file.text());
  }

  async function runPreview() {
    setBusy(true);
    setError('');
    setResult(null);
    try {
      const p = await request('/api/imports/preview', { method: 'POST', body: { csv } });
      setPreview(p);
      setRows(p.rows.map((r) => ({ ...r, keep: r.status === 'NEW' })));
    } catch (e) {
      setError(e.fields?.csv || e.message);
    } finally {
      setBusy(false);
    }
  }

  async function commit() {
    setBusy(true);
    setError('');
    try {
      const chosen = rows.filter((r) => r.keep);
      const res = await request('/api/imports/commit', {
        method: 'POST',
        body: { rows: chosen.map(({ date, description, title, amount, category, ordinal }) => ({ date, description, title, amount, category, ordinal })) },
      });
      setResult(res);
      setPreview(null);
      setCsv('');
    } catch (e) {
      setError(e.message);
    } finally {
      setBusy(false);
    }
  }

  const update = (i, patch) => setRows((rs) => rs.map((r, j) => (j === i ? { ...r, ...patch } : r)));
  const kept = rows.filter((r) => r.keep);
  const sampleNow = () => {
    const d = new Date();
    d.setDate(1);
    d.setMonth(d.getMonth() - (new Date().getDate() < 8 ? 1 : 0));
    const mm = String(d.getMonth() + 1).padStart(2, '0');
    setCsv(SAMPLE.replaceAll('MM', mm).replaceAll('YYYY', d.getFullYear()));
  };

  return (
    <AppShell active="/import">
      <div>
        <h1 className="text-xl font-semibold text-slate-900">Import a bank statement</h1>
        <p className="mt-1 text-sm text-slate-600">
          Upload the CSV your bank's net banking exports. Merchant names are cleaned up, categories follow how you've filed the same merchant before,
          deposits are skipped, and lines you've already imported are never added twice. Nothing is saved until you press Import.
        </p>
      </div>
      {error && <Banner>{error}</Banner>}
      {result && (
        <Banner kind="info" action={<a href={to('/dashboard')} className="font-semibold underline">See them</a>}>
          Imported {result.imported} expense{result.imported === 1 ? '' : 's'}
          {result.skippedDuplicates > 0 && `, skipped ${result.skippedDuplicates} already imported`}.
        </Banner>
      )}

      {!preview && (
        <Card>
          <div className="space-y-3">
            <div className="flex flex-wrap items-center gap-3">
              <label className={`${btn.secondary} cursor-pointer`}>
                Choose CSV file
                <input type="file" accept=".csv,text/csv,text/plain" onChange={(e) => readFile(e.target.files[0])} className="sr-only" />
              </label>
              <span className="text-sm text-slate-500">or paste it below ·</span>
              <button onClick={sampleNow} className="text-sm font-medium text-emerald-700 underline">use a sample HDFC statement</button>
            </div>
            <label className="sr-only" htmlFor="csv">Statement CSV</label>
            <textarea id="csv" value={csv} onChange={(e) => setCsv(e.target.value)} rows={9} spellCheck={false} placeholder="Date,Narration,Withdrawal Amt.,Deposit Amt.,…" className={`${input} font-mono text-xs`} />
            <button onClick={runPreview} disabled={!csv.trim() || busy} className={btn.primary}>{busy ? 'Reading…' : 'Preview'}</button>
          </div>
        </Card>
      )}

      {preview && (
        <Card
          title={`${preview.rows.length} spends found`}
          aside={<span className="text-sm text-slate-500">{preview.creditsSkipped > 0 && `${preview.creditsSkipped} deposits skipped · `}{kept.length} selected · {money(kept.reduce((s, r) => s + Number(r.amount), 0))}</span>}
        >
          {preview.problems.length > 0 && <Banner kind="info">{preview.problems.join(' ')}</Banner>}
          <div className="-mx-5 overflow-x-auto">
            <table className="w-full min-w-[720px] text-sm">
              <thead className="text-left text-xs text-slate-500">
                <tr className="border-b border-slate-100">
                  <th className="px-5 py-2 font-medium"><span className="sr-only">Import</span></th>
                  <th className="py-2 font-medium">Date</th>
                  <th className="py-2 font-medium">Title</th>
                  <th className="py-2 font-medium">Category</th>
                  <th className="py-2 text-right font-medium">Amount</th>
                  <th className="px-5 py-2 font-medium">Status</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-50">
                {rows.map((r, i) => {
                  const [label, tone] = BADGE[r.status];
                  const disabled = r.status === 'ERROR' || r.status === 'DUPLICATE';
                  return (
                    <tr key={i} className={r.keep ? '' : 'text-slate-400'}>
                      <td className="px-5 py-2">
                        <input type="checkbox" checked={r.keep} disabled={disabled} onChange={() => update(i, { keep: !r.keep })} aria-label={`Import line ${r.line}`} className="h-4 w-4 accent-emerald-600" />
                      </td>
                      <td className="whitespace-nowrap py-2">{r.date ? dateLabel(r.date) : '—'}</td>
                      <td className="py-2 pr-3">
                        {disabled ? r.title : (
                          <input value={r.title} maxLength={60} onChange={(e) => update(i, { title: e.target.value })} aria-label={`Title for line ${r.line}`} className="w-full rounded border border-transparent px-1.5 py-1 hover:border-slate-200 focus:border-emerald-500 focus:outline-none" />
                        )}
                        <span className="block truncate px-1.5 text-xs text-slate-400" title={r.description}>{r.description}</span>
                      </td>
                      <td className="py-2 pr-3">
                        {r.category && (
                          <select value={r.category} disabled={disabled} onChange={(e) => update(i, { category: e.target.value, learned: false })} aria-label={`Category for line ${r.line}`} className="rounded border border-slate-200 bg-white px-1.5 py-1">
                            {CATEGORIES.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
                          </select>
                        )}
                        {r.learned && <span className="ml-1.5 text-xs text-slate-400" title="Matches how you filed this merchant before">from history</span>}
                      </td>
                      <td className="py-2 text-right tabular-nums">{r.amount != null ? money(r.amount) : ''}</td>
                      <td className="px-5 py-2">
                        <span className={`whitespace-nowrap rounded px-1.5 py-0.5 text-xs ${tone}`} title={r.note || ''}>{label}</span>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          <div className="mt-4 flex gap-2">
            <button onClick={commit} disabled={!kept.length || kept.some((r) => !r.title.trim()) || busy} className={btn.primary}>
              {busy ? 'Importing…' : `Import ${kept.length} expense${kept.length === 1 ? '' : 's'}`}
            </button>
            <button onClick={() => setPreview(null)} className={btn.secondary}>Back</button>
          </div>
        </Card>
      )}
    </AppShell>
  );
}
