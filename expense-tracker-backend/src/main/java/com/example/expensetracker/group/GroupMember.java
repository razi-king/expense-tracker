package com.example.expensetracker.group;

import java.time.Instant;

import com.example.expensetracker.auth.User;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Someone in a group. Like Splitwise, a member doesn't need an account: `user` is
 * null for a guest ("Diya") and set for someone who joined with the invite code.
 * Balances, shares and settlements all point at members, not users.
 */
@Entity
@Table(name = "group_members", uniqueConstraints = {
		@UniqueConstraint(name = "uq_group_member_user", columnNames = { "group_id", "user_id" }),
		@UniqueConstraint(name = "uq_group_member_name", columnNames = { "group_id", "name" }) })
@Getter
@Setter
@NoArgsConstructor
public class GroupMember {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "group_id", nullable = false)
	private ExpenseGroup group;

	/** Null for a guest without an account. */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id")
	private User user;

	@Column(nullable = false, length = 40)
	private String name;

	@Column(nullable = false, updatable = false)
	private Instant joinedAt = Instant.now();
}
