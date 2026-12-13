package com.example.expensetracker.group;

import java.time.Instant;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** The group's history: who added, changed, deleted or settled what. */
@Entity
@Table(name = "group_activity", indexes = @Index(name = "idx_group_activity_group", columnList = "group_id, id"))
@Getter
@Setter
@NoArgsConstructor
public class GroupActivity {
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "group_id", nullable = false)
	private ExpenseGroup group;

	@Column(nullable = false, length = 40)
	private String actor;

	@Column(nullable = false, length = 200)
	private String message;

	@Column(nullable = false, updatable = false)
	private Instant at = Instant.now();

	public GroupActivity(ExpenseGroup group, String actor, String message) {
		this.group = group;
		this.actor = actor;
		this.message = message.length() > 200 ? message.substring(0, 200) : message;
	}
}
