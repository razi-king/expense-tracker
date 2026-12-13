package com.example.expensetracker.budget;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.expensetracker.auth.User;
import com.example.expensetracker.common.NotFoundException;
import com.example.expensetracker.expense.Category;
import com.example.expensetracker.expense.ExpenseRepository;
import com.example.expensetracker.insight.Stats;
import com.example.expensetracker.recurring.RecurringService;

import lombok.RequiredArgsConstructor;

/**
 * Budgets with a forecast: besides "you've spent 60%", it projects month-end spend
 * from the run-rate so far and warns early ("at this pace you'll spend ₹9,300 of ₹8,000").
 */
@Service
@RequiredArgsConstructor
public class BudgetService {
	private final BudgetRepository budgets;
	private final ExpenseRepository expenses;

	public record BudgetView(Category category, BigDecimal limit, BigDecimal spent, BigDecimal projected,
			int percentUsed, Stats.BudgetStatus status, BigDecimal leftPerDay) {
	}

	/** All budgets for a month, worst first, plus the total across budgeted categories. */
	public record BudgetsResponse(String month, List<BudgetView> budgets, BudgetView total) {
	}

	@Transactional(readOnly = true)
	public BudgetsResponse list(User user, YearMonth month) {
		LocalDate today = RecurringService.today();
		Map<Category, Long> spent = new HashMap<>();
		expenses.totalsByCategory(user.getId(), month.atDay(1), month.atEndOfMonth())
				.forEach(t -> spent.put(t.getCategory(), paise(t.getTotal())));

		List<BudgetView> views = budgets.findByUserIdOrderByCategory(user.getId()).stream()
				.map(b -> view(b.getCategory(), paise(b.getMonthlyLimit()), spent.getOrDefault(b.getCategory(), 0L), month, today))
				.sorted(Comparator.comparing(BudgetView::status).thenComparing(v -> -v.percentUsed()))
				.toList();
		BudgetView total = null;
		if (!views.isEmpty()) {
			long limit = views.stream().mapToLong(v -> paise(v.limit())).sum();
			long sp = views.stream().mapToLong(v -> paise(v.spent())).sum();
			total = view(null, limit, sp, month, today);
		}
		return new BudgetsResponse(month.toString(), views, total);
	}

	@Transactional
	public BudgetsResponse set(User user, Category category, BigDecimal limit) {
		Budget b = budgets.findByUserIdAndCategory(user.getId(), category).orElseGet(() -> {
			Budget n = new Budget();
			n.setUser(user);
			n.setCategory(category);
			return n;
		});
		b.setMonthlyLimit(limit);
		// If two tabs create the same budget at once, the unique key rejects the second
		// (mapped to 409 by GlobalExceptionHandler) and the user simply retries.
		budgets.saveAndFlush(b);
		return list(user, YearMonth.from(RecurringService.today()));
	}

	@Transactional
	public void remove(User user, Category category) {
		budgets.delete(budgets.findByUserIdAndCategory(user.getId(), category)
				.orElseThrow(() -> new NotFoundException("No budget for that category")));
	}

	static BudgetView view(Category c, long limit, long spent, YearMonth month, LocalDate today) {
		long projected = Stats.projectMonthEnd(spent, month, today);
		int percent = limit == 0 ? 0 : (int) Math.min(999, Math.round(spent * 100.0 / limit));
		long daysLeft = month.equals(YearMonth.from(today)) ? month.lengthOfMonth() - today.getDayOfMonth() + 1 : 0;
		Long perDay = daysLeft > 0 ? Math.max(0, (limit - spent) / daysLeft) : null;
		return new BudgetView(c, rupees(limit), rupees(spent), rupees(projected), percent,
				Stats.status(spent, projected, limit), perDay == null ? null : rupees(perDay));
	}

	static long paise(BigDecimal rupees) {
		return rupees.movePointRight(2).longValueExact();
	}

	static BigDecimal rupees(long paise) {
		return BigDecimal.valueOf(paise, 2);
	}
}
