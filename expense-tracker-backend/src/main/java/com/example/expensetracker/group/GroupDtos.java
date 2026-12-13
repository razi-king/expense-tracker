package com.example.expensetracker.group;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

/** Request and response bodies for /api/groups. Amounts are in paise (₹1 = 100). */
public final class GroupDtos {
	private GroupDtos() {
	}

	public record CreateGroupRequest(
			@NotBlank(message = "Give the group a name")
			@Size(max = 60, message = "Name must be at most 60 characters")
			String name) {
	}

	public record AddMemberRequest(
			@NotBlank(message = "Enter a name")
			@Size(max = 40, message = "Name must be at most 40 characters")
			String name) {
	}

	public record JoinRequest(@NotBlank(message = "Enter the invite code") String code) {
	}

	/** value: paise (EXACT), basis points (PERCENT, 1% = 100), weight (SHARES); ignored for EQUAL. */
	public record ShareInput(@NotNull Long memberId, @PositiveOrZero Long value) {
	}

	public record ExpenseRequest(
			@NotBlank(message = "Title is required")
			@Size(max = 60, message = "Title must be at most 60 characters")
			String title,

			@NotNull(message = "Amount is required")
			@Positive(message = "Amount must be greater than zero")
			@Max(value = 1_000_000_000L, message = "Amount is too large")
			Long amountPaise,

			@NotNull(message = "Choose who paid") Long paidBy,

			@NotNull(message = "Choose how to split") Splitter.Type splitType,

			@NotNull(message = "Date is required")
			@PastOrPresent(message = "Date cannot be in the future")
			LocalDate date,

			@NotEmpty(message = "Choose who it's split between")
			@Size(max = 50, message = "Too many people in one split")
			List<@Valid ShareInput> shares,

			/** Required when editing: the version you loaded, so concurrent edits are detected. */
			Long version) {
	}

	public record SettlementRequest(
			@NotNull Long from,
			@NotNull Long to,
			@NotNull @Positive(message = "Amount must be greater than zero") @Max(1_000_000_000L) Long amountPaise) {
	}

	public record MemberView(Long id, String name, boolean you, boolean guest, long balancePaise) {
	}

	public record TransferView(Long from, String fromName, Long to, String toName, long amountPaise) {
	}

	public record ShareView(Long memberId, String name, long sharePaise, long inputValue) {
	}

	public record ExpenseView(Long id, String title, long amountPaise, Long paidBy, String paidByName,
			Splitter.Type splitType, LocalDate date, long version, List<ShareView> shares) {
	}

	public record SettlementView(Long id, Long from, String fromName, Long to, String toName, long amountPaise, Instant at) {
	}

	public record ActivityView(String actor, String message, Instant at) {
	}

	public record GroupSummary(Long id, String name, int members, long yourBalancePaise) {
	}

	/**
	 * Everything the group page needs in one response. `suggestions` is the minimal set of
	 * payments that settles everyone; `greedyPayments` is how many the usual greedy method
	 * would need, so the page can show what the optimiser saved.
	 */
	public record GroupDetail(Long id, String name, String inviteCode, Long you, long totalSpentPaise,
			List<MemberView> members, List<TransferView> suggestions, int greedyPayments,
			List<ExpenseView> expenses, List<SettlementView> settlements, List<ActivityView> activity) {
	}
}
