package com.example.expensetracker.group;

import static org.assertj.core.api.Assertions.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

class SplitterTest {
	private final List<Long> abc = List.of(1L, 2L, 3L);

	@Test
	void equalSplitGivesLeftoverPaiseToTheFirstPeople() {
		assertThat(Splitter.split(100_00, abc, Splitter.Type.EQUAL, null)).containsExactly(
				entry(1L, 33_34L), entry(2L, 33_33L), entry(3L, 33_33L));
	}

	@Test
	void sharesSplitByWeight() {
		assertThat(Splitter.split(100_00, abc, Splitter.Type.SHARES, Map.of(1L, 2L, 2L, 1L, 3L, 1L)))
				.containsExactly(entry(1L, 50_00L), entry(2L, 25_00L), entry(3L, 25_00L));
	}

	@Test
	void percentagesMustAddUpToOneHundred() {
		assertThatThrownBy(() -> Splitter.split(100_00, abc, Splitter.Type.PERCENT, Map.of(1L, 50_00L, 2L, 40_00L, 3L, 5_00L)))
				.isInstanceOf(Splitter.InvalidSplit.class).hasMessage("Percentages must add up to 100% (they add up to 95%)");
	}

	@Test
	void exactAmountsMustAddUpToTheTotal() {
		assertThatThrownBy(() -> Splitter.split(100_00, abc, Splitter.Type.EXACT, Map.of(1L, 50_00L, 2L, 40_00L, 3L, 5_50L)))
				.hasMessage("The amounts add up to ₹95.50, not ₹100");
		assertThat(Splitter.split(100_00, abc, Splitter.Type.EXACT, Map.of(1L, 50_00L, 2L, 40_00L, 3L, 10_00L)))
				.containsValues(50_00L, 40_00L, 10_00L);
	}

	@Test
	void rejectsNonsense() {
		assertThatThrownBy(() -> Splitter.split(0, abc, Splitter.Type.EQUAL, null)).hasMessageContaining("greater than zero");
		assertThatThrownBy(() -> Splitter.split(100, List.of(), Splitter.Type.EQUAL, null)).hasMessageContaining("at least one");
		assertThatThrownBy(() -> Splitter.split(100, List.of(1L, 1L), Splitter.Type.EQUAL, null)).hasMessageContaining("only once");
		assertThatThrownBy(() -> Splitter.split(100, abc, Splitter.Type.SHARES, Map.of())).hasMessageContaining("share");
	}

	/** 20,000 random splits: shares always sum to the total and each is within 1 paisa of exact. */
	@Test
	void randomSplitsAreExactAndFair() {
		Random r = new Random(1);
		for (int t = 0; t < 20_000; t++) {
			long total = 1 + r.nextInt(10_000_000);
			int k = 1 + r.nextInt(8);
			List<Long> people = new ArrayList<>();
			Map<Long, Long> w = new HashMap<>();
			for (long i = 0; i < k; i++) {
				people.add(i);
				w.put(i, (long) r.nextInt(5));
			}
			w.put(0L, w.get(0L) + 1);
			long wSum = w.values().stream().mapToLong(Long::longValue).sum();
			Map<Long, Long> res = Splitter.split(total, people, Splitter.Type.SHARES, w);
			assertThat(res.values().stream().mapToLong(Long::longValue).sum()).isEqualTo(total);
			for (long i = 0; i < k; i++) {
				double exact = (double) total * w.get(i) / wSum;
				assertThat(Math.abs(res.get(i) - exact)).isLessThan(1.0);
			}
		}
	}
}
