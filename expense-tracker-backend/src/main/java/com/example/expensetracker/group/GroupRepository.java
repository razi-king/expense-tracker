package com.example.expensetracker.group;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface GroupRepository extends JpaRepository<ExpenseGroup, Long> {
	Optional<ExpenseGroup> findByInviteCode(String inviteCode);

	boolean existsByInviteCode(String inviteCode);
}
