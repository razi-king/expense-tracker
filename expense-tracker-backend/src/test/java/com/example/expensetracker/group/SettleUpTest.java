package com.example.expensetracker.group;

import static org.assertj.core.api.Assertions.*;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

class SettleUpTest {

	/** The documented case: greedy needs 4 payments, the optimum is 3. */
	@Test
	void beatsGreedyOnTheDocumentedExample() {
		Map<Long, Long> b = Map.of(1L, -4L, 2L, 3L, 3L, 2L, 4L, -5L, 5L, 4L);
		assertThat(SettleUp.greedy(b)).hasSize(4);
		List<SettleUp.Transfer> best = SettleUp.minimal(b);
		assertThat(best).hasSize(3);
		assertSettles(b, best);
	}

	@Test
	void nothingToSettle() {
		assertThat(SettleUp.minimal(Map.of(1L, 0L, 2L, 0L))).isEmpty();
	}

	@Test
	void refusesBalancesThatDontSumToZero() {
		assertThatThrownBy(() -> SettleUp.minimal(Map.of(1L, 5L, 2L, -4L))).isInstanceOf(IllegalArgumentException.class);
	}

	/**
	 * 5,000 random groups of up to 8 people: every answer settles everyone, uses only
	 * positive payments, never more than greedy, and matches a brute-force optimum.
	 */
	@Test
	void randomGroupsAreSettledOptimally() {
		Random r = new Random(42);
		for (int t = 0; t < 5_000; t++) {
			int n = 2 + r.nextInt(7);
			Map<Long, Long> b = new LinkedHashMap<>();
			long sum = 0;
			for (long i = 1; i < n; i++) {
				long v = (r.nextInt(21) - 10) * 100L;
				b.put(i, v);
				sum += v;
			}
			b.put((long) n, -sum);
			List<SettleUp.Transfer> best = SettleUp.minimal(b);
			assertSettles(b, best);
			assertThat(best.size()).isLessThanOrEqualTo(SettleUp.greedy(b).size());
			long[] nz = b.values().stream().mapToLong(Long::longValue).filter(v -> v != 0).toArray();
			int optimum = nz.length == 0 ? 0 : nz.length - maxZeroSumBlocks(nz, (1 << nz.length) - 1);
			assertThat(best).as("balances %s", b).hasSize(optimum);
		}
	}

	@Test
	void largeGroupsFallBackToGreedyButStillSettle() {
		Map<Long, Long> b = new HashMap<>();
		long sum = 0;
		for (long i = 1; i < 25; i++) {
			b.put(i, i * 100);
			sum += i * 100;
		}
		b.put(25L, -sum);
		assertSettles(b, SettleUp.minimal(b));
	}

	private static void assertSettles(Map<Long, Long> balances, List<SettleUp.Transfer> transfers) {
		Map<Long, Long> left = new HashMap<>(balances);
		for (SettleUp.Transfer t : transfers) {
			assertThat(t.paise()).isPositive();
			left.merge(t.from(), t.paise(), Long::sum);
			left.merge(t.to(), -t.paise(), Long::sum);
		}
		assertThat(left.values()).allMatch(v -> v == 0);
	}

	/** Brute force over all set partitions: the most zero-sum blocks the people can form. */
	private static int maxZeroSumBlocks(long[] b, int mask) {
		if (mask == 0) {
			return 0;
		}
		int low = Integer.numberOfTrailingZeros(mask);
		int rest = mask & ~(1 << low);
		int best = Integer.MIN_VALUE / 2;
		for (int sub = rest;; sub = (sub - 1) & rest) {
			int block = sub | (1 << low);
			long s = 0;
			for (int i = 0; i < b.length; i++) {
				if ((block >> i & 1) == 1) {
					s += b[i];
				}
			}
			if (s == 0) {
				best = Math.max(best, 1 + maxZeroSumBlocks(b, mask & ~block));
			}
			if (sub == 0) {
				break;
			}
		}
		return best;
	}
}
