package com.example.expensetracker.imports;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.expensetracker.auth.User;
import com.example.expensetracker.common.BadRequestException;
import com.example.expensetracker.expense.Category;
import com.example.expensetracker.recurring.RecurringService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;

/**
 * Bank-statement import in two steps: preview (parse, clean up, categorise, flag
 * duplicates; nothing saved) and commit (save the rows the user kept).
 *
 * <p>Categories learn from you: if you've ever filed "Chaayos" under Food, the next
 * Chaayos line is Food too, before any keyword rule is consulted.
 */
@Service
@RequiredArgsConstructor
public class ImportService {
	private final JdbcTemplate jdbc;

	public enum RowStatus {
		/** Ready to import. */
		NEW,
		/** Already imported before (same statement line): will be skipped. */
		DUPLICATE,
		/** You entered something with the same date and amount by hand: probably the same spend. */
		POSSIBLE_DUPLICATE,
		/** Couldn't be read. */
		ERROR
	}

	public record PreviewRequest(@NotBlank(message = "Paste or upload a CSV file") @Size(max = 2_000_000, message = "File is too large (2 MB max)") String csv) {
	}

	public record PreviewRow(int line, LocalDate date, String description, String title, BigDecimal amount,
			Category category, boolean learned, int ordinal, RowStatus status, String note) {
	}

	public record Preview(List<PreviewRow> rows, Map<RowStatus, Integer> counts, int creditsSkipped, List<String> problems) {
	}

	public record CommitRow(
			@NotNull LocalDate date,
			@NotBlank @Size(max = 200) String description,
			@NotBlank(message = "Title is required") @Size(max = 60) String title,
			@NotNull @DecimalMin("0.01") @Digits(integer = 10, fraction = 2) BigDecimal amount,
			@NotNull Category category,
			@PositiveOrZero int ordinal) {
	}

	public record CommitRequest(@NotEmpty @Size(max = 2000) List<@Valid CommitRow> rows) {
	}

	public record CommitResult(int imported, int skippedDuplicates) {
	}

	@Transactional(readOnly = true)
	public Preview preview(User user, String csv) {
		LocalDate today = RecurringService.today();
		StatementParser.Result parsed = StatementParser.parse(csv, today);
		Map<String, Category> learned = learnedCategories(user.getId());

		// Ordinal: the 1st, 2nd, ... identical line in this file (two equal coffees are two expenses).
		Map<String, Integer> seen = new HashMap<>();
		List<String> fingerprints = new ArrayList<>();
		List<Integer> ordinals = new ArrayList<>();
		for (StatementParser.Row r : parsed.rows()) {
			if (r.error() != null) {
				ordinals.add(0);
				fingerprints.add(null);
				continue;
			}
			String key = r.date() + "|" + r.amountPaise() + "|" + Categorizer.merchantKey(r.description());
			int ord = seen.merge(key, 1, Integer::sum) - 1;
			ordinals.add(ord);
			fingerprints.add(Categorizer.fingerprint(r.date(), r.amountPaise(), r.description(), ord));
		}
		Set<String> existing = existingFingerprints(user.getId(), fingerprints);
		Set<String> manual = manualDateAmounts(user.getId(), parsed.rows());

		List<PreviewRow> rows = new ArrayList<>();
		Map<RowStatus, Integer> counts = new HashMap<>();
		for (int i = 0; i < parsed.rows().size(); i++) {
			StatementParser.Row r = parsed.rows().get(i);
			RowStatus status;
			String note = null;
			String title = r.error() == null ? Categorizer.merchant(r.description()) : r.description();
			Category cat = null;
			boolean fromHistory = false;
			if (r.error() != null) {
				status = RowStatus.ERROR;
				note = r.error();
			} else {
				Category known = learned.get(title.toLowerCase());
				fromHistory = known != null;
				cat = fromHistory ? known : Categorizer.guess(r.description());
				if (existing.contains(fingerprints.get(i))) {
					status = RowStatus.DUPLICATE;
					note = "Already imported";
				} else if (manual.contains(r.date() + "|" + r.amountPaise())) {
					status = RowStatus.POSSIBLE_DUPLICATE;
					note = "You added an expense with the same date and amount";
				} else {
					status = RowStatus.NEW;
				}
			}
			counts.merge(status, 1, Integer::sum);
			rows.add(new PreviewRow(r.line(), r.date(), r.description(), title,
					r.error() == null ? BigDecimal.valueOf(r.amountPaise(), 2) : null, cat, fromHistory, ordinals.get(i), status, note));
		}
		return new Preview(rows, counts, parsed.creditsSkipped(), parsed.problems());
	}

	/**
	 * Saves the chosen rows. The fingerprint is recomputed here (never trusted from the
	 * client) and `ON CONFLICT DO NOTHING` on (user, fingerprint) makes committing the
	 * same rows twice, or from two tabs at once, import each line exactly once.
	 */
	@Transactional
	public CommitResult commit(User user, List<CommitRow> rows) {
		LocalDate today = RecurringService.today();
		int imported = 0;
		for (CommitRow r : rows) {
			if (r.date().isAfter(today)) {
				throw new BadRequestException("Row for %s is dated in the future".formatted(r.date()));
			}
			long paise = r.amount().movePointRight(2).longValueExact();
			String fp = Categorizer.fingerprint(r.date(), paise, r.description(), r.ordinal());
			imported += jdbc.update("""
					insert into expenses (title, amount, category, spent_on, note, user_id, created_at, source, fingerprint)
					values (?, ?, ?, ?, ?, ?, now(), 'IMPORT', ?)
					on conflict do nothing""",
					r.title().trim(), r.amount(), r.category().name(), r.date(), "Imported from statement", user.getId(), fp);
		}
		return new CommitResult(imported, rows.size() - imported);
	}

	/** Your own most recent category for each title you've used. */
	private Map<String, Category> learnedCategories(Long userId) {
		Map<String, Category> out = new HashMap<>();
		jdbc.query("""
				select distinct on (lower(title)) lower(title) as t, category
				from expenses where user_id = ?
				order by lower(title), created_at desc""",
				rs -> {
					try {
						out.put(rs.getString("t"), Category.valueOf(rs.getString("category")));
					} catch (IllegalArgumentException ignored) {
						// a category that no longer exists: skip
					}
				}, userId);
		return out;
	}

	private Set<String> existingFingerprints(Long userId, List<String> fps) {
		List<String> wanted = fps.stream().filter(f -> f != null).toList();
		Set<String> out = new HashSet<>();
		if (wanted.isEmpty()) {
			return out;
		}
		jdbc.query("select fingerprint from expenses where user_id = ? and fingerprint = any (?)",
				ps -> {
					ps.setLong(1, userId);
					ps.setArray(2, ps.getConnection().createArrayOf("varchar", wanted.toArray()));
				},
				rs -> {
					out.add(rs.getString(1));
				});
		return out;
	}

	/** "date|paise" of expenses you entered yourself in the statement's date range. */
	private Set<String> manualDateAmounts(Long userId, List<StatementParser.Row> rows) {
		LocalDate min = null, max = null;
		for (StatementParser.Row r : rows) {
			if (r.date() == null) {
				continue;
			}
			min = min == null || r.date().isBefore(min) ? r.date() : min;
			max = max == null || r.date().isAfter(max) ? r.date() : max;
		}
		Set<String> out = new HashSet<>();
		if (min == null) {
			return out;
		}
		jdbc.query("""
				select spent_on, amount from expenses
				where user_id = ? and spent_on between ? and ? and (source is null or source = 'MANUAL')""",
				rs -> {
					out.add(rs.getObject("spent_on", LocalDate.class) + "|" + rs.getBigDecimal("amount").movePointRight(2).longValueExact());
				}, userId, min, max);
		return out;
	}
}
