package com.example.expensetracker.group;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GroupActivityRepository extends JpaRepository<GroupActivity, Long> {
	List<GroupActivity> findTop30ByGroupIdOrderByIdDesc(Long groupId);
}
