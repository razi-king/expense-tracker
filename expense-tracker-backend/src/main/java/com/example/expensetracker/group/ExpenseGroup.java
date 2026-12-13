package com.example.expensetracker.group;

import java.time.Instant;

import com.example.expensetracker.auth.User;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A trip, flat or friends' circle whose shared costs are split. */
@Entity
@Table(name = "expense_groups")
@Getter
@Setter
@NoArgsConstructor
public class ExpenseGroup {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false, length = 60)
	private String name;

	/** Shared with friends so they can join; random, unguessable, unique. */
	@Column(name = "invite_code", nullable = false, unique = true, length = 12)
	private String inviteCode;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "created_by", nullable = false)
	private User createdBy;

	@Column(nullable = false, updatable = false)
	private Instant createdAt = Instant.now();
}
