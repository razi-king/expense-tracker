package com.example.expensetracker.budget;

import java.math.BigDecimal;
import java.time.YearMonth;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.example.expensetracker.budget.BudgetService.BudgetsResponse;
import com.example.expensetracker.expense.Category;
import com.example.expensetracker.recurring.RecurringService;
import com.example.expensetracker.security.CurrentUser;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/budgets")
@RequiredArgsConstructor
public class BudgetController {
	private final BudgetService service;
	private final CurrentUser currentUser;

	public record LimitRequest(
			@NotNull(message = "Enter a monthly limit")
			@DecimalMin(value = "1", message = "Limit must be at least ₹1")
			@DecimalMax(value = "100000000", message = "Limit is too large")
			@Digits(integer = 9, fraction = 2, message = "At most 2 decimal places") BigDecimal limit) {
	}

	@GetMapping
	public BudgetsResponse list(@RequestParam(required = false) YearMonth month) {
		return service.list(currentUser.get(), month != null ? month : YearMonth.from(RecurringService.today()));
	}

	@PutMapping("/{category}")
	public BudgetsResponse set(@PathVariable Category category, @Valid @RequestBody LimitRequest req) {
		return service.set(currentUser.get(), category, req.limit());
	}

	@DeleteMapping("/{category}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void remove(@PathVariable Category category) {
		service.remove(currentUser.get(), category);
	}
}
