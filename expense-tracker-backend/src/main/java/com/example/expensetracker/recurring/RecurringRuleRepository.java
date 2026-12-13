package com.example.expensetracker.recurring;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface RecurringRuleRepository extends JpaRepository<RecurringRule, Long> {
	List<RecurringRule> findByUserIdOrderByCreatedAtDesc(Long userId);

	Optional<RecurringRule> findByIdAndUserId(Long id, Long userId);

	/** SELECT … FOR UPDATE: only one catch-up per rule runs at a time. */
	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select r from RecurringRule r where r.id = :id")
	Optional<RecurringRule> lockById(@Param("id") Long id);

	@Query("select r.id from RecurringRule r where r.active = true")
	List<Long> activeIds();

	@Query("select r.id from RecurringRule r where r.active = true and r.user.id = :userId")
	List<Long> activeIdsOf(@Param("userId") Long userId);
}
