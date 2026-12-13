package com.example.expensetracker.group;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Settles a group's debts in the <b>fewest possible payments</b>.
 *
 * <p>Input: each person's net balance in paise (positive = is owed money,
 * negative = owes money; balances sum to zero). Output: who pays whom how much.
 *
 * <h2>Why not just greedy?</h2>
 * The usual approach (largest debtor pays largest creditor, repeat) needs at most
 * n − 1 payments but isn't always minimal. With balances A −4, B +3, C +2, D −5,
 * E +4, greedy makes four payments (D→E 4, A→B 3, A→C 1, D→C 1). But A and E
 * cancel out on their own (A→E 4), and B, C, D settle among themselves in two
 * (D→B 3, D→C 2): three payments. On random groups of up to 7 people, greedy
 * needs an extra payment about 7% of the time.
 *
 * <h2>The exact algorithm</h2>
 * A group of k people whose balances sum to zero can always be settled with k − 1
 * payments. So if the n people with non-zero balances can be partitioned into m
 * zero-sum sub-groups, n − m payments suffice, and that's optimal when m is as
 * large as possible. Finding the maximum m is a dynamic program over subsets:
 *
 * <pre>
 *   best[mask] = max number of zero-sum groups the people in `mask` can be cut into
 *   best[mask] = max over i in mask of best[mask without i], plus 1 if sum(mask) == 0
 * </pre>
 *
 * (Removing people one at a time and counting each time the running set hits zero
 * enumerates every partition into zero-sum blocks.) That's O(2^n · n); for n ≤ 18
 * it's under 5 million steps. Larger groups fall back to greedy, which is still
 * correct, just not guaranteed minimal.
 */
public final class SettleUp {
	private SettleUp() {
	}

	/** One suggested payment. */
	public record Transfer(long from, long to, long paise) {
	}

	/** Largest group solved exactly; 2^18 states × 8 bytes ≈ 2 MB. */
	static final int EXACT_LIMIT = 18;

	public static List<Transfer> minimal(Map<Long, Long> balances) {
		long[] ids = balances.entrySet().stream().filter(e -> e.getValue() != 0)
				.sorted(Map.Entry.comparingByKey()).mapToLong(Map.Entry::getKey).toArray();
		long[] bal = Arrays.stream(ids).map(balances::get).toArray();
		if (Arrays.stream(bal).sum() != 0) {
			throw new IllegalArgumentException("Balances must sum to zero");
		}
		if (ids.length == 0) {
			return List.of();
		}
		if (ids.length > EXACT_LIMIT) {
			return greedy(balances);
		}
		List<Transfer> out = new ArrayList<>();
		for (int[] group : zeroSumGroups(bal)) {
			long[] gIds = new long[group.length];
			long[] gBal = new long[group.length];
			for (int k = 0; k < group.length; k++) {
				gIds[k] = ids[group[k]];
				gBal[k] = bal[group[k]];
			}
			out.addAll(settleGroup(gIds, gBal)); // exactly |group| - 1 payments
		}
		return out;
	}

	/** Splits people into the maximum number of zero-sum groups (indexes into bal). */
	static List<int[]> zeroSumGroups(long[] bal) {
		int n = bal.length;
		int full = (1 << n) - 1;
		long[] sum = new long[1 << n];
		int[] best = new int[1 << n];
		int[] removed = new int[1 << n]; // which person to peel off to reach the best predecessor
		for (int mask = 1; mask <= full; mask++) {
			int low = Integer.numberOfTrailingZeros(mask);
			sum[mask] = sum[mask & (mask - 1)] + bal[low];
			best[mask] = -1;
			for (int i = 0; i < n; i++) {
				if ((mask & (1 << i)) == 0) {
					continue;
				}
				int prev = mask ^ (1 << i);
				if (best[prev] > best[mask]) {
					best[mask] = best[prev];
					removed[mask] = i;
				}
			}
			if (sum[mask] == 0) {
				best[mask]++;
			}
		}
		// Walk back: every time the running set sums to zero, the people peeled off
		// since the previous zero form one independent group.
		List<int[]> groups = new ArrayList<>();
		List<Integer> current = new ArrayList<>();
		int mask = full;
		while (mask != 0) {
			if (sum[mask] == 0 && !current.isEmpty()) {
				groups.add(current.stream().mapToInt(Integer::intValue).toArray());
				current = new ArrayList<>();
			}
			int i = removed[mask];
			current.add(i);
			mask ^= 1 << i;
		}
		groups.add(current.stream().mapToInt(Integer::intValue).toArray());
		return groups;
	}

	/** Settles one zero-sum group in exactly (size − 1) payments: a chain through the members. */
	private static List<Transfer> settleGroup(long[] ids, long[] bal) {
		List<Transfer> out = new ArrayList<>();
		long carry = 0; // what the previous person passes on to the next one in the chain
		for (int k = 0; k < ids.length - 1; k++) {
			carry += bal[k];
			// carry > 0: person k is owed money overall so far -> next person pays them;
			// carry < 0: person k still owes -> they pay the next person.
			if (carry > 0) {
				out.add(new Transfer(ids[k + 1], ids[k], carry));
			} else if (carry < 0) {
				out.add(new Transfer(ids[k], ids[k + 1], -carry));
			}
			// carry is passed along: the next person now holds it.
		}
		return out.stream().filter(t -> t.paise() > 0).toList();
	}

	/** Classic greedy: biggest debtor pays biggest creditor. ≤ n − 1 payments, not always minimal. */
	public static List<Transfer> greedy(Map<Long, Long> balances) {
		Comparator<long[]> byAmount = Comparator.<long[]>comparingLong(a -> a[1]).reversed().thenComparingLong(a -> a[0]);
		PriorityQueue<long[]> creditors = new PriorityQueue<>(byAmount);
		PriorityQueue<long[]> debtors = new PriorityQueue<>(byAmount);
		balances.forEach((id, b) -> {
			if (b > 0) {
				creditors.add(new long[] { id, b });
			} else if (b < 0) {
				debtors.add(new long[] { id, -b });
			}
		});
		List<Transfer> out = new ArrayList<>();
		while (!creditors.isEmpty() && !debtors.isEmpty()) {
			long[] c = creditors.poll();
			long[] d = debtors.poll();
			long pay = Math.min(c[1], d[1]);
			out.add(new Transfer(d[0], c[0], pay));
			if (c[1] > pay) {
				creditors.add(new long[] { c[0], c[1] - pay });
			}
			if (d[1] > pay) {
				debtors.add(new long[] { d[0], d[1] - pay });
			}
		}
		return out;
	}
}
