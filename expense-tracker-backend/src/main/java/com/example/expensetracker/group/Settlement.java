package com.example.expensetracker.group;

import java.time.Instant;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A payment between members that pays down what one owes another. */
@Entity
@Table(name = "settlements", indexes = @Index(name = "idx_settlements_group", columnList = "group_id"))
@Getter
@Setter
@NoArgsConstructor
public class Settlement {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "group_id", nullable = false)
	private ExpenseGroup group;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "from_member", nullable = false)
	private GroupMember from;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "to_member", nullable = false)
	private GroupMember to;

	@Column(name = "amount_paise", nullable = false)
	private long amountPaise;

	@Column(nullable = false, updatable = false)
	private Instant createdAt = Instant.now();
}
