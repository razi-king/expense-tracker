package com.example.expensetracker.group;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A shared cost: one member paid, several owe their share. Amounts in paise. */
@Entity
@Table(name = "group_expenses", indexes = @Index(name = "idx_group_expenses_group", columnList = "group_id, spent_on"))
@Getter
@Setter
@NoArgsConstructor
public class GroupExpense {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "group_id", nullable = false)
	private ExpenseGroup group;

	@Column(nullable = false, length = 60)
	private String title;

	@Column(name = "amount_paise", nullable = false)
	private long amountPaise;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "paid_by", nullable = false)
	private GroupMember paidBy;

	@Enumerated(EnumType.STRING)
	@Column(name = "split_type", nullable = false, length = 10)
	private Splitter.Type splitType;

	@Column(name = "spent_on", nullable = false)
	private LocalDate spentOn;

	@OneToMany(mappedBy = "expense", cascade = CascadeType.ALL, orphanRemoval = true)
	@OrderBy("id")
	private List<ExpenseShare> shares = new ArrayList<>();

	/**
	 * Optimistic lock: two people editing the same expense can't silently overwrite each
	 * other. The second save fails with 409 and the app asks them to reload.
	 */
	@Version
	private long version;

	@Column(nullable = false, updatable = false)
	private Instant createdAt = Instant.now();
}
