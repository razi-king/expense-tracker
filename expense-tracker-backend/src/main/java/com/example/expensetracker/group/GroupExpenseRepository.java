package com.example.expensetracker.group;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupExpenseRepository extends JpaRepository<GroupExpense, Long> {
	/** Latest 100 expenses with payer and shares in one query (no N+1). */
	@EntityGraph(attributePaths = { "paidBy", "shares", "shares.member" })
	List<GroupExpense> findTop100ByGroupIdOrderBySpentOnDescIdDesc(Long groupId);

	@EntityGraph(attributePaths = { "paidBy", "shares", "shares.member" })
	Optional<GroupExpense> findByIdAndGroupId(Long id, Long groupId);

	@Query("select e.paidBy.id as memberId, sum(e.amountPaise) as amount from GroupExpense e where e.group.id = :groupId group by e.paidBy.id")
	List<MemberAmount> paidByMember(@Param("groupId") Long groupId);

	@Query("select s.member.id as memberId, sum(s.sharePaise) as amount from ExpenseShare s where s.expense.group.id = :groupId group by s.member.id")
	List<MemberAmount> owedByMember(@Param("groupId") Long groupId);

	@Query("select coalesce(sum(e.amountPaise), 0) from GroupExpense e where e.group.id = :groupId")
	long totalSpent(@Param("groupId") Long groupId);
}
