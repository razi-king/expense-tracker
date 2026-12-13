package com.example.expensetracker.group;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupMemberRepository extends JpaRepository<GroupMember, Long> {
	List<GroupMember> findByGroupIdOrderById(Long groupId);

	Optional<GroupMember> findByGroupIdAndUserId(Long groupId, Long userId);

	Optional<GroupMember> findByIdAndGroupId(Long id, Long groupId);

	boolean existsByGroupIdAndNameIgnoreCase(Long groupId, String name);

	/** Every group the user belongs to, newest first, with the group loaded in the same query. */
	@Query("select m from GroupMember m join fetch m.group g where m.user.id = :userId order by g.createdAt desc")
	List<GroupMember> findMembershipsOf(@Param("userId") Long userId);
}
