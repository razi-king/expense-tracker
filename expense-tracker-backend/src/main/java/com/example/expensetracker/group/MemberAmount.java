package com.example.expensetracker.group;

/** One row of a per-member sum: member id and an amount in paise (a Spring Data projection). */
public interface MemberAmount {
	Long getMemberId();

	Long getAmount();
}
