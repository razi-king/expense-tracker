package com.example.expensetracker.recurring;

import static org.assertj.core.api.Assertions.*;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.example.expensetracker.recurring.Schedule.Frequency;

class ScheduleTest {
	private static LocalDate d(int y, int m, int day) {
		return LocalDate.of(y, m, day);
	}

	@Test
	void monthlyOnThe31stUsesTheLastDayOfShortMonths() {
		assertThat(Schedule.dueDates(Frequency.MONTHLY, d(2026, 1, 31), null, d(2026, 5, 10)))
				.containsExactly(d(2026, 1, 31), d(2026, 2, 28), d(2026, 3, 31), d(2026, 4, 30));
	}

	@Test
	void catchUpStartsAfterTheLastHandledDateAndIsIdempotent() {
		assertThat(Schedule.dueDates(Frequency.MONTHLY, d(2026, 1, 31), d(2026, 3, 31), d(2026, 4, 30))).containsExactly(d(2026, 4, 30));
		assertThat(Schedule.dueDates(Frequency.MONTHLY, d(2026, 1, 31), d(2026, 4, 30), d(2026, 4, 30))).isEmpty();
	}

	@Test
	void weeklyAndYearly() {
		assertThat(Schedule.dueDates(Frequency.WEEKLY, d(2026, 12, 1), null, d(2026, 12, 20)))
				.containsExactly(d(2026, 12, 1), d(2026, 12, 8), d(2026, 12, 15));
		assertThat(Schedule.dueDates(Frequency.YEARLY, d(2024, 2, 29), null, d(2028, 3, 1)))
				.containsExactly(d(2024, 2, 29), d(2025, 2, 28), d(2026, 2, 28), d(2027, 2, 28), d(2028, 2, 29));
	}

	@Test
	void nothingBeforeTheStartAndCatchUpIsCapped() {
		assertThat(Schedule.dueDates(Frequency.MONTHLY, d(2027, 1, 1), null, d(2026, 12, 31))).isEmpty();
		assertThat(Schedule.dueDates(Frequency.WEEKLY, d(2010, 1, 1), null, d(2026, 12, 13))).hasSize(Schedule.MAX_CATCH_UP);
	}
}
