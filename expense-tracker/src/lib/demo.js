import { request, session } from './api';
import { today } from './format';

const iso = (d) => new Date(d.getTime() - d.getTimezoneOffset() * 60000).toISOString().slice(0, 10);
const daysAgo = (n) => {
  const d = new Date();
  d.setDate(d.getDate() - n);
  return iso(d);
};

/**
 * One click to a full account: a throwaway user with four months of spending,
 * budgets, two recurring bills and the demo trip group. Nothing is shared
 * between demo visitors.
 */
export async function startDemo(onSlow) {
  const id = Math.random().toString(36).slice(2, 8);
  const password = crypto.getRandomValues(new Uint32Array(4)).join('-');
  const res = await request('/api/auth/register', {
    method: 'POST',
    body: { name: `demo_${id}`, email: `demo_${id}@example.com`, password },
    onSlow,
  });
  session.save(res);

  const spends = [
    ['Swiggy', 420, 'FOOD', 2], ['Uber', 310, 'TRANSPORT', 3], ['Zepto groceries', 1860, 'FOOD', 5],
    ['Myntra', 2499, 'SHOPPING', 6], ['Metro card', 500, 'TRANSPORT', 9], ['Apollo Pharmacy', 640, 'HEALTH', 11],
    ['Swiggy', 380, 'FOOD', 36], ['Zepto groceries', 1720, 'FOOD', 40], ['Uber', 260, 'TRANSPORT', 44],
    ['Swiggy', 450, 'FOOD', 66], ['BookMyShow', 900, 'ENTERTAINMENT', 70], ['Zepto groceries', 1640, 'FOOD', 72],
    ['Swiggy', 410, 'FOOD', 98], ['Zepto groceries', 1580, 'FOOD', 101], ['Udemy', 499, 'EDUCATION', 104],
  ];
  await Promise.all(spends.map(([title, amount, category, ago]) =>
    request('/api/expenses', { method: 'POST', body: { title, amount, category, date: daysAgo(ago), note: '' } })));
  await Promise.all([
    request('/api/budgets/FOOD', { method: 'PUT', body: { limit: 4000 } }),
    request('/api/budgets/SHOPPING', { method: 'PUT', body: { limit: 3000 } }),
    request('/api/budgets/TRANSPORT', { method: 'PUT', body: { limit: 2500 } }),
    request('/api/recurring', { method: 'POST', body: { title: 'Rent', amount: 18000, category: 'BILLS', frequency: 'MONTHLY', startDate: daysAgo(95) } }),
    request('/api/recurring', { method: 'POST', body: { title: 'Netflix', amount: 649, category: 'ENTERTAINMENT', frequency: 'MONTHLY', startDate: daysAgo(80) } }),
    request('/api/groups/demo', { method: 'POST' }),
  ]);
  return today();
}
