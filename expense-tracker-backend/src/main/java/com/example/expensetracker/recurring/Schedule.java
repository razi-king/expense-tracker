package com.example.expensetracker.recurring;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

/**
 * When does a recurring expense fall due? Pure date arithmetic, unit-tested.
 *
 * <p>Monthly rules anchor on a day of the month; a rule for the 31st falls on the
 * last day of shorter months (30 Apr, 28 or 29 Feb) instead of skipping them.
 */
public final class Schedule {
	private Schedule() {
	}

	/** How often it repeats. */
	public enum Frequency {
		WEEKLY, MONTHLY, YEARLY
	}

	/** Upper bound for one catch-up, so a rule left off for years can't flood the table. */
	public static final int MAX_CATCH_UP = 366;

	/**
	 * All due dates in (after, until], in order, never more than {@link #MAX_CATCH_UP}.
	 *
	 * @param start first possible date (the rule never fires before it)
	 * @param after last date already handled, or null if none yet
	 */
	public static List<LocalDate> dueDates(Frequency f, LocalDate start, LocalDate after, LocalDate until) {
		List<LocalDate> out = new ArrayList<>();
		LocalDate from = after == null ? start : after.plusDays(1);
		if (from.isBefore(start)) {
			from = start;
		}
		LocalDate d = firstOnOrAfter(f, start, from);
		while (!d.isAfter(until) && out.size() < MAX_CATCH_UP) {
			out.add(d);
			d = next(f, start, d);
		}
		return out;
	}

	/** The occurrence after d, for a rule anchored on start. */
	static LocalDate next(Frequency f, LocalDate start, LocalDate d) {
		return switch (f) {
			case WEEKLY -> d.plusWeeks(1);
			case MONTHLY -> onDay(YearMonth.from(d).plusMonths(1), start.getDayOfMonth());
			case YEARLY -> onDay(YearMonth.of(d.getYear() + 1, start.getMonth()), start.getDayOfMonth());
		};
	}

	static LocalDate firstOnOrAfter(Frequency f, LocalDate start, LocalDate from) {
		return switch (f) {
			case WEEKLY -> from.with(TemporalAdjusters.nextOrSame(DayOfWeek.from(start)));
			case MONTHLY -> {
				LocalDate d = onDay(YearMonth.from(from), start.getDayOfMonth());
				yield d.isBefore(from) ? onDay(YearMonth.from(from).plusMonths(1), start.getDayOfMonth()) : d;
			}
			case YEARLY -> {
				LocalDate d = onDay(YearMonth.of(from.getYear(), start.getMonth()), start.getDayOfMonth());
				yield d.isBefore(from) ? onDay(YearMonth.of(from.getYear() + 1, start.getMonth()), start.getDayOfMonth()) : d;
			}
		};
	}

	/** Day `day` of the month, or the month's last day if it's shorter. */
	static LocalDate onDay(YearMonth m, int day) {
		return m.atDay(Math.min(day, m.lengthOfMonth()));
	}
}
