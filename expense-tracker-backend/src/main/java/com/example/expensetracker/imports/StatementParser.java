package com.example.expensetracker.imports;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Reads a bank-statement CSV into spending rows. Pure Java, no Spring.
 *
 * <p>Real statements vary a lot, so this finds the columns by their header names
 * rather than by position, and copes with:
 * <ul>
 * <li>quoted fields with commas and doubled quotes ("Swiggy, Bandra" / "say ""hi""")</li>
 * <li>one signed Amount column, or separate Debit/Withdrawal and Credit/Deposit columns,
 *     or an Amount column next to a Dr/Cr type column</li>
 * <li>amounts like ₹1,23,456.50 (Indian grouping), (450.00) or 450.00 Dr</li>
 * <li>dates as 2026-12-01, 01/12/2026, 01-12-2026, 01-Dec-2026, 01/12/26 or 1 Dec 2026</li>
 * </ul>
 * Only money going out becomes an expense; credits (refunds, salary) are skipped and counted.
 */
public final class StatementParser {
	private StatementParser() {
	}

	/** One line of the statement after parsing. error != null means it couldn't be used. */
	public record Row(int line, LocalDate date, String description, long amountPaise, String error) {
	}

	/** Everything the import preview needs. */
	public record Result(List<Row> rows, int creditsSkipped, List<String> problems) {
	}

	private static final int MAX_ROWS = 2000;

	private static final List<DateTimeFormatter> DATE_FORMATS = List.of(
			DateTimeFormatter.ISO_LOCAL_DATE,
			fmt("dd/MM/yyyy"), fmt("d/M/yyyy"), fmt("dd-MM-yyyy"), fmt("d-M-yyyy"),
			fmt("dd-MMM-yyyy"), fmt("d-MMM-yyyy"), fmt("dd MMM yyyy"), fmt("d MMM yyyy"),
			fmt("dd/MM/yy"), fmt("d/M/yy"), fmt("dd-MMM-yy"), fmt("dd.MM.yyyy"));

	private static DateTimeFormatter fmt(String p) {
		return new DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(p).toFormatter(Locale.ENGLISH);
	}

	private static final Pattern NOT_AMOUNT = Pattern.compile("[^0-9.\\-]");

	public static Result parse(String csv, LocalDate today) {
		List<List<String>> table = readCsv(csv);
		List<String> problems = new ArrayList<>();
		if (table.isEmpty()) {
			return new Result(List.of(), 0, List.of("The file is empty"));
		}
		// The header is the first row that names a date column (some banks put a title block above it).
		int headerAt = -1;
		for (int i = 0; i < Math.min(table.size(), 15) && headerAt < 0; i++) {
			if (find(table.get(i), "date", "txn date", "transaction date", "value date") >= 0) {
				headerAt = i;
			}
		}
		if (headerAt < 0) {
			return new Result(List.of(), 0, List.of("Couldn't find a header row with a Date column"));
		}
		List<String> h = table.get(headerAt);
		int date = find(h, "date", "txn date", "transaction date", "value date");
		int desc = find(h, "description", "narration", "details", "particulars", "remarks", "merchant", "payee");
		int amount = find(h, "amount", "amount (inr)", "amount(inr)", "transaction amount");
		int debit = find(h, "debit", "withdrawal", "withdrawal amt.", "withdrawal amount", "debit amount", "dr");
		int credit = find(h, "credit", "deposit", "deposit amt.", "deposit amount", "credit amount", "cr");
		int type = find(h, "type", "dr/cr", "cr/dr", "transaction type");
		if (desc < 0) {
			return new Result(List.of(), 0, List.of("Couldn't find a Description / Narration column"));
		}
		if (amount < 0 && debit < 0) {
			return new Result(List.of(), 0, List.of("Couldn't find an Amount or Debit column"));
		}

		// With one signed Amount column and no type column: if any amount is negative, the
		// negatives are the spending; otherwise every row is spending.
		boolean negativesAreDebits = false;
		if (amount >= 0 && type < 0) {
			for (int i = headerAt + 1; i < table.size(); i++) {
				Long v = money(cell(table.get(i), amount));
				if (v != null && v < 0) {
					negativesAreDebits = true;
					break;
				}
			}
		}

		List<Row> rows = new ArrayList<>();
		int credits = 0;
		for (int i = headerAt + 1; i < table.size(); i++) {
			List<String> r = table.get(i);
			int line = i + 1;
			if (r.stream().allMatch(String::isBlank)) {
				continue;
			}
			if (rows.size() >= MAX_ROWS) {
				problems.add("Only the first %d rows were read".formatted(MAX_ROWS));
				break;
			}
			String d = cell(r, desc).replaceAll("\\s+", " ").trim();
			LocalDate when = date(cell(r, date));
			if (when == null) {
				// Footer lines ("Closing balance", "Total") have no date: ignore them quietly.
				if (!d.isEmpty() && !cell(r, date).isBlank()) {
					rows.add(new Row(line, null, d, 0, "Unrecognised date \"%s\"".formatted(cell(r, date))));
				}
				continue;
			}
			Long spent;
			if (debit >= 0) {
				Long dr = money(cell(r, debit));
				Long cr = credit >= 0 ? money(cell(r, credit)) : null;
				if (dr == null || dr == 0) {
					if (cr != null && cr != 0) {
						credits++;
						continue;
					}
					spent = null;
				} else {
					spent = Math.abs(dr);
				}
			} else {
				Long v = money(cell(r, amount));
				if (v == null) {
					spent = null;
				} else if (type >= 0) {
					String t = cell(r, type).trim().toUpperCase(Locale.ROOT);
					if (t.startsWith("CR") || t.startsWith("CREDIT")) {
						credits++;
						continue;
					}
					spent = Math.abs(v);
				} else if (negativesAreDebits) {
					if (v >= 0) {
						credits++;
						continue;
					}
					spent = -v;
				} else {
					spent = v;
				}
			}
			String error = null;
			if (spent == null || spent == 0) {
				error = "No amount";
			} else if (when.isAfter(today)) {
				error = "Date is in the future";
			} else if (d.isEmpty()) {
				error = "No description";
			} else if (spent > 99_999_999_99L) {
				error = "Amount is too large";
			}
			rows.add(new Row(line, when, d.length() > 60 ? d.substring(0, 60).trim() : d, spent == null ? 0 : spent, error));
		}
		return new Result(rows, credits, problems);
	}

	/** Parses an amount to paise. Handles ₹, commas, spaces, (negatives) and Dr/Cr suffixes. */
	static Long money(String raw) {
		if (raw == null) {
			return null;
		}
		String s = raw.trim().toUpperCase(Locale.ROOT);
		if (s.isEmpty() || s.equals("-")) {
			return null;
		}
		boolean negative = false;
		if (s.startsWith("(") && s.endsWith(")")) {
			negative = true;
			s = s.substring(1, s.length() - 1);
		}
		if (s.endsWith("DR")) {
			negative = true;
			s = s.substring(0, s.length() - 2);
		} else if (s.endsWith("CR")) {
			s = s.substring(0, s.length() - 2);
		}
		s = NOT_AMOUNT.matcher(s).replaceAll("");
		if (s.startsWith("-")) {
			negative = !negative;
			s = s.substring(1);
		}
		if (s.isEmpty() || s.chars().filter(c -> c == '.').count() > 1 || s.contains("-")) {
			return null;
		}
		try {
			long paise = new java.math.BigDecimal(s).movePointRight(2).setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
			return negative ? -paise : paise;
		} catch (NumberFormatException | ArithmeticException e) {
			return null;
		}
	}

	static LocalDate date(String raw) {
		String s = raw == null ? "" : raw.trim();
		// Some exports add a time: "01/12/2026 14:03:22". Keep the date part.
		int space = s.indexOf(' ');
		if (space > 0 && s.indexOf(':') > space) {
			s = s.substring(0, space);
		}
		for (DateTimeFormatter f : DATE_FORMATS) {
			try {
				LocalDate d = LocalDate.parse(s, f);
				// "yy" formats map 26 -> 2026, which is what we want for statements.
				return d;
			} catch (DateTimeParseException ignored) {
				// try the next format
			}
		}
		return null;
	}

	private static int find(List<String> header, String... names) {
		for (String n : names) {
			for (int i = 0; i < header.size(); i++) {
				if (header.get(i).trim().equalsIgnoreCase(n)) {
					return i;
				}
			}
		}
		return -1;
	}

	private static String cell(List<String> row, int i) {
		return i >= 0 && i < row.size() ? row.get(i) : "";
	}

	/** RFC 4180 CSV: quoted fields, "" escapes, commas and newlines inside quotes. */
	static List<List<String>> readCsv(String text) {
		List<List<String>> rows = new ArrayList<>();
		List<String> row = new ArrayList<>();
		StringBuilder field = new StringBuilder();
		boolean quoted = false;
		String s = text.startsWith("﻿") ? text.substring(1) : text; // Excel's BOM
		for (int i = 0; i < s.length(); i++) {
			char c = s.charAt(i);
			if (quoted) {
				if (c == '"' && i + 1 < s.length() && s.charAt(i + 1) == '"') {
					field.append('"');
					i++;
				} else if (c == '"') {
					quoted = false;
				} else {
					field.append(c);
				}
			} else if (c == '"') {
				quoted = true;
			} else if (c == ',') {
				row.add(field.toString());
				field.setLength(0);
			} else if (c == '\n' || c == '\r') {
				if (c == '\r' && i + 1 < s.length() && s.charAt(i + 1) == '\n') {
					i++;
				}
				row.add(field.toString());
				field.setLength(0);
				rows.add(row);
				row = new ArrayList<>();
			} else {
				field.append(c);
			}
		}
		if (field.length() > 0 || !row.isEmpty()) {
			row.add(field.toString());
			rows.add(row);
		}
		return rows;
	}
}
