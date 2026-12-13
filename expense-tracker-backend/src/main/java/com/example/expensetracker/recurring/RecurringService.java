package com.example.expensetracker.recurring;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.expensetracker.auth.User;
import com.example.expensetracker.common.BadRequestException;
import com.example.expensetracker.common.NotFoundException;
import com.example.expensetracker.expense.Category;

import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;

/**
 * Recurring expenses. The interesting part is {@link #catchUp}: Render's free plan
 * puts the server to sleep, so a daily job can't be trusted to run every day.
 * Instead each rule remembers the last date it handled, and catch-up creates every
 * expense that fell due since, whenever it runs (on start-up, hourly, and when the
 * user opens the app). Running it twice, or on two servers at once, can't create
 * duplicates: the rule row is locked while it runs and a unique key on
 * (rule, date) backs that up.
 */
@Service
@RequiredArgsConstructor
public class RecurringService {
	private final RecurringRuleRepository rules;
	private final JdbcTemplate jdbc;

	public static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

	public record RuleRequest(
			@NotBlank(message = "Title is required") @Size(max = 60, message = "Title must be at most 60 characters") String title,
			@NotNull(message = "Amount is required") @DecimalMin(value = "0.01", message = "Amount must be greater than zero")
			@Digits(integer = 10, fraction = 2, message = "Amount can have at most 2 decimal places") BigDecimal amount,
			@NotNull(message = "Category is required") Category category,
			@NotNull(message = "Choose how often") Schedule.Frequency frequency,
			@NotNull(message = "Start date is required") LocalDate startDate,
			Boolean active) {
	}

	public record RuleView(Long id, String title, BigDecimal amount, Category category, Schedule.Frequency frequency,
			LocalDate startDate, LocalDate lastRunOn, LocalDate nextDue, boolean active) {
	}

	/** Lists the user's rules, first catching up anything that fell due. */
	@Transactional
	public List<RuleView> list(User user) {
		catchUpUser(user);
		LocalDate today = today();
		return rules.findByUserIdOrderByCreatedAtDesc(user.getId()).stream().map(r -> view(r, today)).toList();
	}

	@Transactional
	public RuleView create(User user, RuleRequest req) {
		LocalDate today = today();
		if (req.startDate().isBefore(today.minusYears(1))) {
			throw new BadRequestException("Start date can be at most a year ago");
		}
		RecurringRule r = new RecurringRule();
		r.setUser(user);
		apply(r, req);
		rules.saveAndFlush(r);
		catchUp(r.getId(), today); // a start date in the past backfills right away
		return view(rules.findById(r.getId()).orElseThrow(), today);
	}

	/** Edits apply from now on; expenses already created keep their amounts. */
	@Transactional
	public RuleView update(User user, Long id, RuleRequest req) {
		RecurringRule r = rules.findByIdAndUserId(id, user.getId()).orElseThrow(() -> new NotFoundException("Rule not found"));
		if (!r.getStartDate().equals(req.startDate()) && r.getLastRunOn() != null) {
			throw new BadRequestException("The start date can't change once expenses have been created from it");
		}
		apply(r, req);
		return view(r, today());
	}

	/** Deletes the rule; expenses it already created stay in your history. */
	@Transactional
	public void delete(User user, Long id) {
		RecurringRule r = rules.findByIdAndUserId(id, user.getId()).orElseThrow(() -> new NotFoundException("Rule not found"));
		rules.delete(r);
	}

	@Transactional
	public int catchUpUser(User user) {
		int made = 0;
		for (Long id : rules.activeIdsOf(user.getId())) {
			made += catchUp(id, today());
		}
		return made;
	}

	/**
	 * Creates the expenses for every due date of one rule since it last ran.
	 * Returns how many were created. Safe to call any number of times, concurrently.
	 */
	@Transactional
	public int catchUp(Long ruleId, LocalDate today) {
		RecurringRule r = rules.lockById(ruleId).orElse(null); // waits if another catch-up holds it
		if (r == null || !r.isActive()) {
			return 0;
		}
		List<LocalDate> due = Schedule.dueDates(r.getFrequency(), r.getStartDate(), r.getLastRunOn(), today);
		int made = 0;
		for (LocalDate d : due) {
			made += jdbc.update("""
					insert into expenses (title, amount, category, spent_on, note, user_id, created_at, source, recurring_rule_id)
					values (?, ?, ?, ?, ?, ?, now(), 'RECURRING', ?)
					on conflict do nothing""",
					r.getTitle(), r.getAmount(), r.getCategory().name(), d, "Recurring", r.getUser().getId(), r.getId());
		}
		if (!due.isEmpty()) {
			r.setLastRunOn(due.get(due.size() - 1));
		}
		return made;
	}

	private static void apply(RecurringRule r, RuleRequest req) {
		r.setTitle(req.title().trim());
		r.setAmount(req.amount());
		r.setCategory(req.category());
		r.setFrequency(req.frequency());
		r.setStartDate(req.startDate());
		if (req.active() != null) {
			r.setActive(req.active());
		}
	}

	private static RuleView view(RecurringRule r, LocalDate today) {
		LocalDate after = r.getLastRunOn() != null ? r.getLastRunOn() : r.getStartDate().minusDays(1);
		if (after.isBefore(today.minusDays(1))) {
			after = today.minusDays(1);
		}
		List<LocalDate> next = Schedule.dueDates(r.getFrequency(), r.getStartDate(), after, today.plusYears(2));
		return new RuleView(r.getId(), r.getTitle(), r.getAmount(), r.getCategory(), r.getFrequency(), r.getStartDate(),
				r.getLastRunOn(), r.isActive() && !next.isEmpty() ? next.get(0) : null, r.isActive());
	}

	public static LocalDate today() {
		return LocalDate.now(ZONE);
	}
}
