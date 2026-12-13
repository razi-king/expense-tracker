package com.example.expensetracker.imports;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import com.example.expensetracker.expense.Category;

/**
 * Turns a raw statement description into a clean merchant name, a category guess
 * and a duplicate fingerprint. Pure Java.
 *
 * <p>Statement lines are noisy: "UPI/412345678901/SWIGGY INSTAMART/swiggy@icici/Pay".
 * {@link #merchant} strips the payment-rail prefixes, reference numbers and handles
 * so "Swiggy Instamart" is what's matched, stored and shown.
 */
public final class Categorizer {
	private Categorizer() {
	}

	/** First keyword hit wins, so more specific words come first. */
	private static final Map<String, Category> KEYWORDS = new LinkedHashMap<>();
	static {
		put(Category.FOOD, "swiggy", "zomato", "dominos", "domino's", "pizza", "mcdonald", "kfc", "starbucks", "cafe",
				"restaurant", "bakery", "chaayos", "haldiram", "blinkit", "zepto", "instamart", "bigbasket", "grocer", "dmart");
		put(Category.TRANSPORT, "uber", "ola", "rapido", "irctc", "metro", "fuel", "petrol", "hpcl", "bpcl", "indian oil",
				"fastag", "parking", "redbus");
		put(Category.TRAVEL, "makemytrip", "goibibo", "indigo", "air india", "akasa", "vistara", "spicejet", "oyo", "airbnb",
				"booking.com", "cleartrip", "hotel");
		put(Category.BILLS, "electricity", "bescom", "mseb", "tata power", "adani", "airtel", "jio", "vodafone", " vi ", "bsnl",
				"broadband", "act fibernet", "gas", "water bill", "rent", "insurance", "lic", "emi");
		put(Category.ENTERTAINMENT, "netflix", "spotify", "prime video", "hotstar", "bookmyshow", "pvr", "inox", "youtube",
				"steam", "playstation");
		put(Category.HEALTH, "pharmacy", "apollo", "medplus", "1mg", "netmeds", "pharmeasy", "hospital", "clinic", "diagnostic",
				"gym", "cult.fit");
		put(Category.EDUCATION, "udemy", "coursera", "byju", "unacademy", "school", "college", "university", "book", "kindle");
		put(Category.SHOPPING, "amazon", "flipkart", "myntra", "ajio", "meesho", "nykaa", "decathlon", "ikea", "croma",
				"reliance digital", "lifestyle", "zara", "h&m");
	}

	private static void put(Category c, String... words) {
		for (String w : words) {
			KEYWORDS.put(w, c);
		}
	}

	private static final Pattern RAIL = Pattern.compile(
			"^(UPI|IMPS|NEFT|RTGS|POS|ECOM|ATM|ACH|NACH|BIL|ONL|INB|MMT)[\\s/:\\-]+", Pattern.CASE_INSENSITIVE);
	private static final Pattern HANDLE = Pattern.compile("\\S+@\\S+");
	// Reference numbers, masked cards (4XXXXX1234), IFSC codes (ICIC0000001): any token with 4+ digits.
	private static final Pattern LONG_NUMBER = Pattern.compile("\\b\\w*\\d{4,}\\w*\\b");
	private static final Pattern SEPARATORS = Pattern.compile("[/|*_#\\-]+");
	private static final Pattern SPACES = Pattern.compile("\\s+");
	private static final List<String> NOISE = List.of("PAY", "PAYMENT", "UPI", "TXN", "REF", "DR", "CR", "PVT", "LTD",
			"INDIA", "ACH", "POS", "NEFT", "IMPS", "ECOM", "PAYTM", "PHONEPE", "GPAY");

	/** "UPI/412345678901/SWIGGY INSTAMART/swiggy@icici/Pay" -> "Swiggy Instamart". */
	public static String merchant(String description) {
		String s = description == null ? "" : description.trim();
		for (int i = 0; i < 2; i++) {
			s = RAIL.matcher(s).replaceFirst("");
		}
		// Split on separators first: in "SWIGGY-swiggy@icici-ICIC0000001" the handle must
		// not swallow the merchant name glued to it.
		s = SEPARATORS.matcher(s).replaceAll(" ");
		s = HANDLE.matcher(s).replaceAll(" ");
		s = LONG_NUMBER.matcher(s).replaceAll(" ");
		StringBuilder out = new StringBuilder();
		for (String word : SPACES.split(s.trim())) {
			if (word.length() < 2 || NOISE.contains(word.toUpperCase(Locale.ROOT))) {
				continue;
			}
			if (out.length() > 0) {
				out.append(' ');
			}
			out.append(word.length() <= 3 && word.equals(word.toUpperCase(Locale.ROOT)) && word.chars().anyMatch(Character::isLetter)
					? word // keep short acronyms like KFC, PVR, H&M
					: Character.toUpperCase(word.charAt(0)) + word.substring(1).toLowerCase(Locale.ROOT));
			if (out.length() > 40) {
				break;
			}
		}
		String m = out.toString().trim();
		return m.isEmpty() ? (description == null ? "" : description.trim()) : m;
	}

	/** A category guess from keywords, or OTHER. */
	public static Category guess(String description) {
		String s = " " + description.toLowerCase(Locale.ROOT) + " ";
		for (var e : KEYWORDS.entrySet()) {
			if (s.contains(e.getKey())) {
				return e.getValue();
			}
		}
		return Category.OTHER;
	}

	/** Lower-case merchant: the key for "you categorised this merchant before" learning. */
	public static String merchantKey(String description) {
		return merchant(description).toLowerCase(Locale.ROOT);
	}

	/**
	 * Identifies one statement line so importing the same statement twice skips what's
	 * already in. `ordinal` separates genuinely identical lines in one file (two ₹120 coffees
	 * at the same café on the same day are two expenses, not a duplicate).
	 */
	public static String fingerprint(LocalDate date, long amountPaise, String description, int ordinal) {
		String key = date + "|" + amountPaise + "|" + merchantKey(description) + "|" + ordinal;
		try {
			byte[] h = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(h, 0, 16); // 128 bits is plenty for one person's statements
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e); // SHA-256 is always present in the JDK
		}
	}
}
