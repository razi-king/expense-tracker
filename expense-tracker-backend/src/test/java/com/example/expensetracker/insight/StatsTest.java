package com.example.expensetracker.insight;

import static org.assertj.core.api.Assertions.*;

import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.Test;

class StatsTest {
	private final LocalDate today = LocalDate.of(2026, 12, 13);

	@Test
	void projectsFromTheRunRate() {
		assertThat(Stats.projectMonthEnd(13_000_00, YearMonth.of(2026, 12), today)).isEqualTo(31_000_00);
		assertThat(Stats.projectMonthEnd(5_00, YearMonth.of(2026, 11), today)).isEqualTo(5_00);
		assertThat(Stats.projectMonthEnd(5_00, YearMonth.of(2027, 1), today)).isZero();
	}

	@Test
	void budgetStatusesWorstFirst() {
		assertThat(Stats.status(10_000, 10_000, 10_000)).isEqualTo(Stats.BudgetStatus.OVER);
		assertThat(Stats.status(8_000, 8_100, 10_000)).isEqualTo(Stats.BudgetStatus.WARNING);
		assertThat(Stats.status(5_000, 12_000, 10_000)).isEqualTo(Stats.BudgetStatus.AT_RISK);
		assertThat(Stats.status(1_000, 2_000, 10_000)).isEqualTo(Stats.BudgetStatus.ON_TRACK);
	}

	@Test
	void flagsOnlyGenuinelyUnusualSpending() {
		long[] usual = { 2000_00, 2500_00, 2200_00, 1800_00 };
		assertThat(Stats.unusual(9000_00, usual)).isTrue();
		assertThat(Stats.unusual(2600_00, usual)).isFalse();
		assertThat(Stats.unusual(2400_00, new long[] { 100_00, 100_00, 100_00 })).isTrue(); // flat history, big jump
		assertThat(Stats.unusual(9000_00, new long[] { 1, 2 })).isFalse(); // too little history
	}

	@Test
	void changePercent() {
		assertThat(Stats.changePercent(1000, 1500)).isEqualTo(50);
		assertThat(Stats.changePercent(0, 5)).isNull();
	}
}
