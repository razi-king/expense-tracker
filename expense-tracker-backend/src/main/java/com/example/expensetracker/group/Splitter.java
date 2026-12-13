package com.example.expensetracker.group;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Splits an amount (in paise) between people so the shares always add up to the
 * total exactly. Pure Java, no Spring, so every rule is unit-tested directly.
 *
 * <p>Rounding uses the <b>largest remainder method</b>: everyone first gets the
 * rounded-down share, then the paise left over go one each to the people whose
 * exact share lost the most to rounding (ties go to whoever is listed first, so the
 * result is deterministic). ₹100 split three ways is 33.34 + 33.33 + 33.33, never
 * 33.33 × 3 = 99.99 with a paisa vanishing.
 */
public final class Splitter {
	private Splitter() {
	}

	/** How the amount is divided. */
	public enum Type {
		/** Everyone pays the same. Values are ignored. */
		EQUAL,
		/** Values are each person's amount in paise; they must add up to the total. */
		EXACT,
		/** Values are percentages in basis points (1% = 100); they must add up to 10,000. */
		PERCENT,
		/** Values are weights, e.g. 2 shares vs 1 share for someone who had double. */
		SHARES
	}

	/** Thrown for a split that can't be honoured; the message is safe to show to users. */
	public static final class InvalidSplit extends IllegalArgumentException {
		public InvalidSplit(String message) {
			super(message);
		}
	}

	/**
	 * @param totalPaise amount to split, > 0
	 * @param people     who shares it, in display order (keys of the result keep this order)
	 * @param values     per person, meaning depends on type (ignored for EQUAL)
	 * @return each person's share in paise, summing exactly to totalPaise
	 */
	public static Map<Long, Long> split(long totalPaise, List<Long> people, Type type, Map<Long, Long> values) {
		if (totalPaise <= 0) {
			throw new InvalidSplit("Amount must be greater than zero");
		}
		if (people.isEmpty()) {
			throw new InvalidSplit("Pick at least one person to split with");
		}
		if (people.stream().distinct().count() != people.size()) {
			throw new InvalidSplit("Each person can appear only once in a split");
		}
		return switch (type) {
			case EQUAL -> byWeights(totalPaise, people, ones(people));
			case EXACT -> exact(totalPaise, people, values);
			case PERCENT -> {
				long sum = sum(people, values);
				if (sum != 10_000) {
					throw new InvalidSplit("Percentages must add up to 100%% (they add up to %s%%)".formatted(fmtPercent(sum)));
				}
				yield byWeights(totalPaise, people, values);
			}
			case SHARES -> {
				if (sum(people, values) <= 0) {
					throw new InvalidSplit("Give at least one person a share");
				}
				yield byWeights(totalPaise, people, values);
			}
		};
	}

	private static Map<Long, Long> exact(long total, List<Long> people, Map<Long, Long> values) {
		long sum = sum(people, values);
		if (sum != total) {
			throw new InvalidSplit("The amounts add up to ₹%s, not ₹%s".formatted(rupees(sum), rupees(total)));
		}
		Map<Long, Long> out = new LinkedHashMap<>();
		for (Long p : people) {
			out.put(p, values.getOrDefault(p, 0L));
		}
		return out;
	}

	/** Largest-remainder allocation of total in proportion to weights. */
	static Map<Long, Long> byWeights(long total, List<Long> people, Map<Long, Long> weights) {
		long weightSum = sum(people, weights);
		long[] base = new long[people.size()];
		long[] remainder = new long[people.size()];
		long allocated = 0;
		for (int i = 0; i < people.size(); i++) {
			long w = weights.getOrDefault(people.get(i), 0L);
			// total * w can exceed a long only for absurd inputs; Math.multiplyExact fails loudly if so.
			long scaled = Math.multiplyExact(total, w);
			base[i] = scaled / weightSum;
			remainder[i] = scaled % weightSum;
			allocated += base[i];
		}
		// Hand out the leftover paise to the largest remainders (stable: earlier person wins ties).
		List<Integer> order = new ArrayList<>();
		for (int i = 0; i < people.size(); i++) {
			order.add(i);
		}
		order.sort((a, b) -> Long.compare(remainder[b], remainder[a]));
		for (int k = 0; k < total - allocated; k++) {
			base[order.get(k)]++;
		}
		Map<Long, Long> out = new LinkedHashMap<>();
		for (int i = 0; i < people.size(); i++) {
			out.put(people.get(i), base[i]);
		}
		return out;
	}

	private static Map<Long, Long> ones(List<Long> people) {
		Map<Long, Long> m = new LinkedHashMap<>();
		people.forEach(p -> m.put(p, 1L));
		return m;
	}

	private static long sum(List<Long> people, Map<Long, Long> values) {
		long s = 0;
		for (Long p : people) {
			long v = values == null ? 0 : values.getOrDefault(p, 0L);
			if (v < 0) {
				throw new InvalidSplit("Values can't be negative");
			}
			s = Math.addExact(s, v);
		}
		return s;
	}

	static String rupees(long paise) {
		return paise % 100 == 0 ? Long.toString(paise / 100) : "%d.%02d".formatted(paise / 100, paise % 100);
	}

	private static String fmtPercent(long basisPoints) {
		return basisPoints % 100 == 0 ? Long.toString(basisPoints / 100) : "%d.%02d".formatted(basisPoints / 100, basisPoints % 100);
	}
}
