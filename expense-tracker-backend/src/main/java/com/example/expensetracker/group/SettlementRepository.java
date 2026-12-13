package com.example.expensetracker.group;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {
	@EntityGraph(attributePaths = { "from", "to" })
	List<Settlement> findTop50ByGroupIdOrderByIdDesc(Long groupId);

	@Query("select s.from.id as memberId, sum(s.amountPaise) as amount from Settlement s where s.group.id = :groupId group by s.from.id")
	List<MemberAmount> sentByMember(@Param("groupId") Long groupId);

	@Query("select s.to.id as memberId, sum(s.amountPaise) as amount from Settlement s where s.group.id = :groupId group by s.to.id")
	List<MemberAmount> receivedByMember(@Param("groupId") Long groupId);
}
