package com.example.expensetracker.budget;

import java.math.BigDecimal;

import com.example.expensetracker.auth.User;
import com.example.expensetracker.expense.Category;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A monthly spending limit for one category. One per user and category. */
@Entity
@Table(name = "budgets", uniqueConstraints = @UniqueConstraint(name = "uq_budget", columnNames = { "user_id", "category" }))
@Getter
@Setter
@NoArgsConstructor
public class Budget {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private Category category;

	@Column(name = "monthly_limit", nullable = false, precision = 12, scale = 2)
	private BigDecimal monthlyLimit;
}
