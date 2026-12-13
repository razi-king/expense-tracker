package com.example.expensetracker.recurring;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

import com.example.expensetracker.auth.User;
import com.example.expensetracker.expense.Category;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** "Netflix, ₹649, every month on the 5th." Expenses are generated from it as they fall due. */
@Entity
@Table(name = "recurring_rules", indexes = @Index(name = "idx_recurring_user", columnList = "user_id"))
@Getter
@Setter
@NoArgsConstructor
public class RecurringRule {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Column(nullable = false, length = 60)
	private String title;

	@Column(nullable = false, precision = 12, scale = 2)
	private BigDecimal amount;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Category category;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 10)
	private Schedule.Frequency frequency;

	/** First due date; also the anchor (day of month / weekday / date of year). */
	@Column(name = "start_date", nullable = false)
	private LocalDate startDate;

	/** Last due date already turned into an expense. Null until the first one. */
	@Column(name = "last_run_on")
	private LocalDate lastRunOn;

	@Column(nullable = false)
	private boolean active = true;

	@Column(nullable = false, updatable = false)
	private Instant createdAt = Instant.now();
}
