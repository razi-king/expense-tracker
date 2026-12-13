package com.example.expensetracker.budget;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.example.expensetracker.expense.Category;

public interface BudgetRepository extends JpaRepository<Budget, Long> {
	List<Budget> findByUserIdOrderByCategory(Long userId);

	Optional<Budget> findByUserIdAndCategory(Long userId, Category category);
}
