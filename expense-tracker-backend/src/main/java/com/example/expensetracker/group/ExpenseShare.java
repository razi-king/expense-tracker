package com.example.expensetracker.group;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One member's part of a shared expense. */
@Entity
@Table(name = "expense_shares", uniqueConstraints = @UniqueConstraint(name = "uq_share", columnNames = { "expense_id", "member_id" }))
@Getter
@Setter
@NoArgsConstructor
public class ExpenseShare {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "expense_id", nullable = false)
	private GroupExpense expense;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "member_id", nullable = false)
	private GroupMember member;

	/** What this member owes, in paise. */
	@Column(name = "share_paise", nullable = false)
	private long sharePaise;

	/** What was typed in (paise, basis points or shares), so the edit form can show it again. */
	@Column(name = "input_value", nullable = false)
	private long inputValue;
}
