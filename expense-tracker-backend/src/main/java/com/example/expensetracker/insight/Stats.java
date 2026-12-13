package com.example.expensetracker.insight;

import java.time.LocalDate;
import java.time.YearMonth;

/** Small, pure statistics used by budgets and insights. Amounts in paise. */
public final class Stats {
	private Stats() {
	}

	/**
	 * Month-end forecast from the run-rate so far: spent ÷ days elapsed × days in month.
	 * For a past month it's simply what was spent; for a future month, zero.
	 */
	public static long projectMonthEnd(long spentPaise, YearMonth month, LocalDate today) {
		YearMonth now = YearMonth.from(today);
		if (month.isBefore(now)) {
			return spentPaise;
		}
		if (month.isAfter(now)) {
			return 0;
		}
		int elapsed = today.getDayOfMonth();
		return Math.round((double) spentPaise / elapsed * month.lengthOfMonth());
	}

	/** Budget health, worst first. */
	public enum BudgetStatus {
		OVER, WARNING, AT_RISK, ON_TRACK
	}

	/** OVER: spent ≥ limit. WARNING: ≥ 80% spent. AT_RISK: on pace to exceed it. */
	public static BudgetStatus status(long spent, long projected, long limit) {
		if (spent >= limit) {
			return BudgetStatus.OVER;
		}
		if (spent * 100 >= limit * 80) {
			return BudgetStatus.WARNING;
		}
		if (projected > limit) {
			return BudgetStatus.AT_RISK;
		}
		return BudgetStatus.ON_TRACK;
	}

	/** Mean and sample standard deviation. */
	public record Spread(double mean, double sd) {
	}

	public static Spread spread(long[] values) {
		if (values.length == 0) {
			return new Spread(0, 0);
		}
		double mean = 0;
		for (long v : values) {
			mean += v;
		}
		mean /= values.length;
		if (values.length < 2) {
			return new Spread(mean, 0);
		}
		double ss = 0;
		for (long v : values) {
			ss += (v - mean) * (v - mean);
		}
		return new Spread(mean, Math.sqrt(ss / (values.length - 1)));
	}

	/**
	 * Is this month's spend in a category unusually high compared to the same person's
	 * previous months? Needs 3+ months of history, a z-score above 2 and at least ₹500
	 * above normal, so small or new categories don't raise false alarms. A flat history
	 * (sd 0) counts any jump of ₹500+ and 50%+ as unusual.
	 */
	public static boolean unusual(long current, long[] history) {
		if (history.length < 3) {
			return false;
		}
		Spread s = spread(history);
		double excess = current - s.mean();
		if (excess < 500_00) {
			return false;
		}
		if (s.sd() == 0) {
			return current >= s.mean() * 1.5;
		}
		return excess / s.sd() > 2;
	}

	/** Percentage change from previous to current, or null when there's no previous spend. */
	public static Integer changePercent(long previous, long current) {
		if (previous == 0) {
			return null;
		}
		return (int) Math.round((current - previous) * 100.0 / previous);
	}
}
