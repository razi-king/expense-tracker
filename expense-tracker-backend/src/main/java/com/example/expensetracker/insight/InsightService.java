package com.example.expensetracker.insight;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.expensetracker.auth.User;
import com.example.expensetracker.expense.Category;

import lombok.RequiredArgsConstructor;

/**
 * Spending insights computed in SQL and checked with simple statistics:
 * month-over-month change per category, "unusually high" spend against your own
 * last six months, top merchants, a weekday pattern and how much is recurring.
 */
@Service
@RequiredArgsConstructor
public class InsightService {
	private final JdbcTemplate jdbc;

	public record CategoryInsight(Category category, BigDecimal thisMonth, BigDecimal lastMonth, Integer changePercent,
			BigDecimal sixMonthAverage, boolean unusual) {
	}

	public record Merchant(String title, int count, BigDecimal total) {
	}

	public record Insights(String month, List<CategoryInsight> categories, List<Merchant> topMerchants,
			List<BigDecimal> byWeekday, int recurringPercent, List<String> highlights) {
	}

	@Transactional(readOnly = true)
	public Insights insights(User user, YearMonth month) {
		YearMonth first = month.minusMonths(6);
		// Category × month totals for the 7 months ending at `month`, in one query.
		Map<Category, long[]> series = new HashMap<>(); // index 0..6, 6 = this month
		jdbc.query("""
				select category, date_trunc('month', spent_on)::date as m, sum(amount) as total
				from expenses
				where user_id = ? and spent_on between ? and ?
				group by 1, 2""",
				rs -> {
					Category c;
					try {
						c = Category.valueOf(rs.getString("category"));
					} catch (IllegalArgumentException e) {
						return;
					}
					YearMonth m = YearMonth.from(rs.getObject("m", LocalDate.class));
					int idx = (int) (m.getYear() * 12L + m.getMonthValue() - (first.getYear() * 12L + first.getMonthValue()));
					if (idx >= 0 && idx <= 6) {
						series.computeIfAbsent(c, k -> new long[7])[idx] = rs.getBigDecimal("total").movePointRight(2).longValueExact();
					}
				},
				user.getId(), first.atDay(1), month.atEndOfMonth());

		List<CategoryInsight> categories = new ArrayList<>();
		List<String> highlights = new ArrayList<>();
		series.forEach((c, s) -> {
			long now = s[6], prev = s[5];
			long[] history = new long[6];
			System.arraycopy(s, 0, history, 0, 6);
			// Only months that had spending count as history (a new category isn't "unusual").
			long[] active = java.util.Arrays.stream(history).filter(v -> v > 0).toArray();
			Stats.Spread spread = Stats.spread(active);
			boolean unusual = Stats.unusual(now, active);
			if (now == 0 && prev == 0) {
				return;
			}
			categories.add(new CategoryInsight(c, rupees(now), rupees(prev), Stats.changePercent(prev, now),
					rupees(Math.round(spread.mean())), unusual));
			if (unusual) {
				highlights.add("%s is unusually high this month: ₹%s against a usual ₹%s."
						.formatted(label(c), whole(now), whole(Math.round(spread.mean()))));
			}
		});
		categories.sort(Comparator.comparing(CategoryInsight::thisMonth).reversed());

		List<Merchant> merchants = jdbc.query("""
				select min(title) as title, count(*) as n, sum(amount) as total
				from expenses
				where user_id = ? and spent_on between ? and ?
				group by lower(title)
				order by sum(amount) desc
				limit 5""",
				(rs, i) -> new Merchant(rs.getString("title"), rs.getInt("n"), rs.getBigDecimal("total")),
				user.getId(), month.atDay(1), month.atEndOfMonth());

		// Spending by weekday over the 90 days up to the end of the month (Monday first).
		LocalDate end = month.atEndOfMonth();
		long[] weekday = new long[7];
		jdbc.query("""
				select extract(isodow from spent_on)::int as d, sum(amount) as total
				from expenses where user_id = ? and spent_on between ? and ?
				group by 1""",
				rs -> {
					weekday[rs.getInt("d") - 1] = rs.getBigDecimal("total").movePointRight(2).longValueExact();
				},
				user.getId(), end.minusDays(89), end);
		List<BigDecimal> byWeekday = java.util.Arrays.stream(weekday).mapToObj(InsightService::rupees).toList();

		Integer recurring = jdbc.queryForObject("""
				select case when sum(amount) = 0 or sum(amount) is null then 0
				       else round(100 * coalesce(sum(amount) filter (where source = 'RECURRING'), 0) / sum(amount))::int end
				from expenses where user_id = ? and spent_on between ? and ?""",
				Integer.class, user.getId(), month.atDay(1), month.atEndOfMonth());

		int peak = 0;
		for (int i = 1; i < 7; i++) {
			if (weekday[i] > weekday[peak]) {
				peak = i;
			}
		}
		if (weekday[peak] > 0) {
			highlights.add("You spend the most on %ss.".formatted(
					List.of("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday").get(peak)));
		}
		categories.stream().filter(ci -> ci.changePercent() != null && ci.changePercent() <= -25).findFirst()
				.ifPresent(ci -> highlights.add("%s is down %d%% on last month.".formatted(label(ci.category()), -ci.changePercent())));

		return new Insights(month.toString(), categories, merchants, byWeekday, recurring == null ? 0 : recurring, highlights);
	}

	private static BigDecimal rupees(long paise) {
		return BigDecimal.valueOf(paise, 2);
	}

	private static String whole(long paise) {
		return String.format("%,d", Math.round(paise / 100.0));
	}

	private static String label(Category c) {
		String n = c.name().toLowerCase();
		return Character.toUpperCase(n.charAt(0)) + n.substring(1);
	}
}
