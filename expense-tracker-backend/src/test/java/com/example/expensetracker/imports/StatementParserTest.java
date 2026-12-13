package com.example.expensetracker.imports;

import static org.assertj.core.api.Assertions.*;

import java.time.LocalDate;

import org.junit.jupiter.api.Test;

import com.example.expensetracker.expense.Category;

class StatementParserTest {
	private final LocalDate today = LocalDate.of(2026, 12, 13);

	@Test
	void readsAnHdfcStyleStatement() {
		String csv = """
				HDFC BANK Ltd.
				Statement of account

				Date,Narration,Chq./Ref.No.,Value Dt,Withdrawal Amt.,Deposit Amt.,Closing Balance
				01/12/26,UPI-SWIGGY-swiggy@icici-ICIC0000001-412345678901-Pay,0000412345678901,01/12/26,"1,249.00",,"84,000.00"
				02/12/26,NEFT CR-SALARY ACME PVT LTD,N123,02/12/26,,"95,000.00","1,79,000.00"
				03/12/26,POS 4XXXXX1234 UBER INDIA SYSTEMS,0,03/12/26,312.5,,
				04/12/26,"ACH D- AIRTEL, BROADBAND",0,04/12/26,999.00,,
				,Closing balance,,,,,"1,76,000.00"
				""";
		var r = StatementParser.parse(csv, today);
		assertThat(r.creditsSkipped()).isEqualTo(1);
		assertThat(r.rows()).extracting(StatementParser.Row::amountPaise).containsExactly(1249_00L, 312_50L, 999_00L);
		assertThat(r.rows()).extracting(StatementParser.Row::date)
				.containsExactly(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), LocalDate.of(2026, 12, 4));
		assertThat(r.rows().get(2).description()).isEqualTo("ACH D- AIRTEL, BROADBAND");
	}

	@Test
	void readsATypeColumnAndManyDateFormats() {
		String csv = """
				Txn Date,Description,Amount,Type
				01 Dec 2026,\"Zomato \"\"Gold\"\"\",450.00,DR
				05-Dec-2026,Refund Amazon,999,CR
				2026-12-06,Netflix,"₹649",Dr
				2026-12-25,Future thing,10,DR
				""";
		var r = StatementParser.parse(csv, today);
		assertThat(r.creditsSkipped()).isEqualTo(1);
		assertThat(r.rows()).hasSize(3);
		assertThat(r.rows().get(0).description()).isEqualTo("Zomato \"Gold\"");
		assertThat(r.rows().get(1).amountPaise()).isEqualTo(649_00);
		assertThat(r.rows().get(2).error()).isEqualTo("Date is in the future");
	}

	@Test
	void signedAmountsTreatNegativesAsSpending() {
		String csv = "Date,Details,Amount\n2026-12-01,Coffee,-120\n2026-12-01,Coffee,-120\n2026-12-02,Refund,500\n2026-12-03,Book,(250.00)\n";
		var r = StatementParser.parse(csv, today);
		assertThat(r.creditsSkipped()).isEqualTo(1);
		assertThat(r.rows()).extracting(StatementParser.Row::amountPaise).containsExactly(120_00L, 120_00L, 250_00L);
	}

	@Test
	void explainsWhatsMissing() {
		assertThat(StatementParser.parse("hello,world\n1,2\n", today).problems()).containsExactly("Couldn't find a header row with a Date column");
		assertThat(StatementParser.parse("", today).problems()).containsExactly("The file is empty");
		assertThat(StatementParser.parse("Date,Amount\n2026-12-01,5\n", today).problems().get(0)).contains("Description");
	}

	@Test
	void parsesAmounts() {
		assertThat(StatementParser.money("₹1,23,456.50")).isEqualTo(123456_50L);
		assertThat(StatementParser.money("(450.00)")).isEqualTo(-450_00L);
		assertThat(StatementParser.money("450.00 Dr")).isEqualTo(-450_00L);
		assertThat(StatementParser.money("12.345")).isEqualTo(12_35L);
		assertThat(StatementParser.money("1.2.3")).isNull();
		assertThat(StatementParser.money("-")).isNull();
	}

	@Test
	void cleansMerchantsAndGuessesCategories() {
		assertThat(Categorizer.merchant("UPI/412345678901/SWIGGY INSTAMART/swiggy@icici/Pay")).isEqualTo("Swiggy Instamart");
		assertThat(Categorizer.merchant("UPI-SWIGGY-swiggy@icici-ICIC0000001-412345678901-Pay")).isEqualTo("Swiggy");
		assertThat(Categorizer.merchant("POS 4XXXXX1234 UBER INDIA SYSTEMS")).isEqualTo("Uber Systems");
		assertThat(Categorizer.merchant("KFC BANDRA")).isEqualTo("KFC Bandra");
		assertThat(Categorizer.guess("UPI/1/SWIGGY")).isEqualTo(Category.FOOD);
		assertThat(Categorizer.guess("NETFLIX.COM")).isEqualTo(Category.ENTERTAINMENT);
		assertThat(Categorizer.guess("Random shop 22")).isEqualTo(Category.OTHER);
	}

	@Test
	void fingerprintsIgnoreNoiseButKeepIdenticalLinesApart() {
		assertThat(Categorizer.fingerprint(today, 120, "UPI/1234567/COFFEE DAY/x@y", 0))
				.isEqualTo(Categorizer.fingerprint(today, 120, "POS COFFEE DAY", 0));
		assertThat(Categorizer.fingerprint(today, 120, "Coffee", 0)).isNotEqualTo(Categorizer.fingerprint(today, 120, "Coffee", 1));
	}
}
