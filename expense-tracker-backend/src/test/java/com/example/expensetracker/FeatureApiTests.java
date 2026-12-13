package com.example.expensetracker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Groups, budgets, recurring expenses, statement import and insights, end to end on Postgres. */
@SpringBootTest
@AutoConfigureMockMvc
class FeatureApiTests {
	@Autowired
	MockMvc mvc;
	@Autowired
	ObjectMapper json;

	// The system clock, not IST: request validation (@PastOrPresent) uses it, and it is never ahead of IST.
	private final LocalDate today = LocalDate.now();

	// ------------------------------------------------------------------ helpers

	private String user() throws Exception {
		String name = "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
		String res = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content("{\"name\":\"%s\",\"email\":\"%s@example.com\",\"password\":\"s3cret-pass\"}".formatted(name, name)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return "Bearer " + json.readTree(res).get("token").asText();
	}

	private ResultActions send(MockHttpServletRequestBuilder req, String auth, String body) throws Exception {
		req.header("Authorization", auth);
		if (body != null) {
			req.contentType(MediaType.APPLICATION_JSON).content(body);
		}
		return mvc.perform(req);
	}

	private JsonNode read(ResultActions r) throws Exception {
		return json.readTree(r.andReturn().getResponse().getContentAsString());
	}

	private long memberId(JsonNode group, String name) {
		for (JsonNode m : group.get("members")) {
			if (m.get("name").asText().equals(name)) {
				return m.get("id").asLong();
			}
		}
		throw new AssertionError("no member " + name);
	}

	private String groupExpense(String title, long paise, long paidBy, String type, String shares, Long version) {
		return """
				{"title":"%s","amountPaise":%d,"paidBy":%d,"splitType":"%s","date":"%s","shares":%s%s}"""
				.formatted(title, paise, paidBy, type, today, shares, version == null ? "" : ",\"version\":" + version);
	}

	private void spend(String auth, String title, String amount, String category, LocalDate date) throws Exception {
		send(post("/api/expenses"), auth, """
				{"title":"%s","amount":%s,"category":"%s","date":"%s"}""".formatted(title, amount, category, date))
				.andExpect(status().isCreated());
	}

	// ------------------------------------------------------------------ groups

	@Test
	void demoGroupSettlesInFewerPaymentsThanGreedy() throws Exception {
		JsonNode g = read(send(post("/api/groups/demo"), user(), null).andExpect(status().isCreated()));
		assertThat(g.get("members")).hasSize(5);
		assertThat(g.get("expenses")).hasSize(7);
		long sum = 0;
		for (JsonNode m : g.get("members")) {
			sum += m.get("balancePaise").asLong();
		}
		assertThat(sum).as("balances always sum to zero").isZero();
		assertThat(g.get("suggestions").size()).isLessThan(g.get("greedyPayments").asInt());
	}

	@Test
	void splitEditSettleAndPrivacy() throws Exception {
		String alice = user();
		JsonNode g = read(send(post("/api/groups"), alice, "{\"name\":\"Flat 4B\"}").andExpect(status().isCreated()));
		long groupId = g.get("id").asLong();
		long a = g.get("you").asLong();
		long b = memberId(read(send(post("/api/groups/" + groupId + "/members"), alice, "{\"name\":\"Bilal\"}")), "Bilal");
		send(post("/api/groups/" + groupId + "/members"), alice, "{\"name\":\"bilal\"}").andExpect(status().isConflict());

		// Bob joins with the invite code.
		String bob = user();
		JsonNode joined = read(send(post("/api/groups/join"), bob, "{\"code\":\"%s\"}".formatted(g.get("inviteCode").asText()))
				.andExpect(status().isOk()));
		long c = joined.get("you").asLong();

		// ₹100 split three ways: 33.34 + 33.33 + 33.33, Alice paid.
		String shares = "[{\"memberId\":%d},{\"memberId\":%d},{\"memberId\":%d}]".formatted(a, b, c);
		JsonNode afterAdd = read(send(post("/api/groups/" + groupId + "/expenses"), alice,
				groupExpense("Groceries", 100_00, a, "EQUAL", shares, null)).andExpect(status().isCreated()));
		JsonNode exp = afterAdd.get("expenses").get(0);
		assertThat(exp.get("shares").findValuesAsText("sharePaise")).containsExactly("3334", "3333", "3333");
		assertThat(afterAdd.get("members").findValuesAsText("balancePaise")).contains("6666", "-3333");

		// Percentages that don't add up are explained, not saved.
		send(post("/api/groups/" + groupId + "/expenses"), alice, groupExpense("Bad", 100_00, a, "PERCENT",
				"[{\"memberId\":%d,\"value\":5000},{\"memberId\":%d,\"value\":4000}]".formatted(a, b), null))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value(containsString("add up to 100%")));

		// Edit with the right version works; the stale version is rejected.
		long id = exp.get("id").asLong(), v = exp.get("version").asLong();
		String path = "/api/groups/" + groupId + "/expenses/" + id;
		send(put(path), bob, groupExpense("Groceries", 90_00, a, "EQUAL", shares, v)).andExpect(status().isOk());
		send(put(path), alice, groupExpense("Groceries", 120_00, a, "EQUAL", shares, v))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.message").value(containsString("Someone else changed")));

		// Bob pays Alice back his ₹30: he's square.
		JsonNode settled = read(send(post("/api/groups/" + groupId + "/settlements"), bob,
				"{\"from\":%d,\"to\":%d,\"amountPaise\":3000}".formatted(c, a)).andExpect(status().isCreated()));
		for (JsonNode m : settled.get("members")) {
			if (m.get("id").asLong() == c) {
				assertThat(m.get("balancePaise").asLong()).isZero();
			}
		}
		assertThat(settled.get("activity").size()).isGreaterThanOrEqualTo(4);

		// Strangers see nothing.
		String eve = user();
		send(get("/api/groups/" + groupId), eve, null).andExpect(status().isNotFound());
		send(delete(path), eve, null).andExpect(status().isNotFound());
		send(get("/api/groups"), eve, null).andExpect(jsonPath("$", hasSize(0)));
	}

	// ------------------------------------------------------------------ budgets

	@Test
	void budgetsProjectAndRankWorstFirst() throws Exception {
		String auth = user();
		YearMonth month = YearMonth.from(today);
		spend(auth, "Dinner", "4500", "FOOD", today);
		spend(auth, "Metro", "100", "TRANSPORT", today);

		send(put("/api/budgets/FOOD"), auth, "{\"limit\":4000}").andExpect(status().isOk());
		send(put("/api/budgets/TRANSPORT"), auth, "{\"limit\":5000}").andExpect(status().isOk());
		send(put("/api/budgets/FOOD"), auth, "{\"limit\":0}").andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.limit").exists());

		JsonNode res = read(send(get("/api/budgets").param("month", month.toString()), auth, null).andExpect(status().isOk()));
		JsonNode first = res.get("budgets").get(0);
		assertThat(first.get("category").asText()).isEqualTo("FOOD");
		assertThat(first.get("status").asText()).isEqualTo("OVER");
		assertThat(res.get("total").get("spent").decimalValue()).isEqualByComparingTo("4600");

		send(delete("/api/budgets/FOOD"), auth, null).andExpect(status().isNoContent());
		send(get("/api/budgets").param("month", month.toString()), auth, null).andExpect(jsonPath("$.budgets", hasSize(1)));
	}

	// ------------------------------------------------------------------ recurring

	@Test
	void recurringRulesBackfillExactlyOnce() throws Exception {
		String auth = user();
		LocalDate start = today.minusMonths(2);
		JsonNode rule = read(send(post("/api/recurring"), auth, """
				{"title":"Rent","amount":15000,"category":"BILLS","frequency":"MONTHLY","startDate":"%s"}""".formatted(start))
				.andExpect(status().isCreated()));
		assertThat(rule.get("lastRunOn").asText()).isNotEmpty();
		assertThat(LocalDate.parse(rule.get("nextDue").asText())).isAfter(today);

		// Three months of rent, each once, even after the list endpoint catches up again.
		int count = 0;
		for (int i = 0; i <= 2; i++) {
			String m = YearMonth.from(start.plusMonths(i)).toString();
			JsonNode list = read(send(get("/api/expenses").param("month", m), auth, null));
			for (JsonNode e : list) {
				if (e.get("title").asText().equals("Rent")) {
					count++;
					assertThat(e.get("source").asText()).isEqualTo("RECURRING");
				}
			}
		}
		assertThat(count).isEqualTo(3);

		send(post("/api/recurring"), auth, """
				{"title":"","amount":-1,"category":"BILLS","frequency":"MONTHLY","startDate":"%s"}""".formatted(today))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fields.title").exists())
				.andExpect(jsonPath("$.fields.amount").exists());

		String other = user();
		send(delete("/api/recurring/" + rule.get("id").asLong()), other, null).andExpect(status().isNotFound());
		send(delete("/api/recurring/" + rule.get("id").asLong()), auth, null).andExpect(status().isNoContent());
	}

	// ------------------------------------------------------------------ imports

	@Test
	void importPreviewLearnsCategoriesAndCommitIsIdempotent() throws Exception {
		String auth = user();
		LocalDate d1 = today.minusDays(3), d2 = today.minusDays(2);
		// Filed "Chaayos" under Bills once: the importer should follow that, not its keyword guess.
		spend(auth, "Chaayos", "10", "BILLS", today.minusDays(20));
		// A hand-entered ₹1,249 on d1 should be flagged as a possible duplicate.
		spend(auth, "Dinner out", "1249", "FOOD", d1);

		String csv = """
				Date,Narration,Withdrawal Amt.,Deposit Amt.
				%1$s,UPI/412345678901/SWIGGY/swiggy@icici/Pay,"1,249.00",
				%2$s,UPI/412345678902/CHAAYOS/chaayos@hdfc/Pay,180,
				%2$s,UPI/412345678903/CHAAYOS/chaayos@hdfc/Pay,180,
				%2$s,NEFT CR SALARY,,50000
				""".formatted(d1.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")),
				d2.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy")));

		JsonNode preview = read(send(post("/api/imports/preview"), auth, json.writeValueAsString(java.util.Map.of("csv", csv)))
				.andExpect(status().isOk()));
		JsonNode rows = preview.get("rows");
		assertThat(rows).hasSize(3);
		assertThat(preview.get("creditsSkipped").asInt()).isEqualTo(1);
		assertThat(rows.get(0).get("status").asText()).isEqualTo("POSSIBLE_DUPLICATE");
		assertThat(rows.get(1).get("title").asText()).isEqualTo("Chaayos");
		assertThat(rows.get(1).get("category").asText()).isEqualTo("BILLS");
		assertThat(rows.get(1).get("learned").asBoolean()).isTrue();
		assertThat(rows.get(1).get("ordinal").asInt()).isZero();
		assertThat(rows.get(2).get("ordinal").asInt()).isEqualTo(1);

		List<String> commitRows = new ArrayList<>();
		for (JsonNode r : rows) {
			commitRows.add("""
					{"date":"%s","description":%s,"title":%s,"amount":%s,"category":"%s","ordinal":%d}"""
					.formatted(r.get("date").asText(), json.writeValueAsString(r.get("description").asText()),
							json.writeValueAsString(r.get("title").asText()), r.get("amount").asText(),
							r.get("category").asText(), r.get("ordinal").asInt()));
		}
		String body = "{\"rows\":[" + String.join(",", commitRows) + "]}";

		// Two tabs press "Import" at once: every line lands exactly once.
		var pool = Executors.newFixedThreadPool(2);
		Callable<JsonNode> commit = () -> read(send(post("/api/imports/commit"), auth, body).andExpect(status().isOk()));
		Future<JsonNode> f1 = pool.submit(commit), f2 = pool.submit(commit);
		int imported = f1.get().get("imported").asInt() + f2.get().get("imported").asInt();
		pool.shutdown();
		assertThat(imported).isEqualTo(3);

		JsonNode again = read(send(post("/api/imports/preview"), auth, json.writeValueAsString(java.util.Map.of("csv", csv))));
		assertThat(again.get("rows").findValuesAsText("status")).containsOnly("DUPLICATE");

		send(post("/api/imports/preview"), auth, "{\"csv\":\"\"}").andExpect(status().isBadRequest());
	}

	// ------------------------------------------------------------------ insights

	@Test
	void insightsFlagUnusualSpending() throws Exception {
		String auth = user();
		YearMonth now = YearMonth.from(today);
		for (int i = 1; i <= 4; i++) {
			spend(auth, "Swiggy", String.valueOf(2000 + i * 100), "FOOD", now.minusMonths(i).atDay(5));
		}
		spend(auth, "Swiggy", "9000", "FOOD", today);

		JsonNode res = read(send(get("/api/insights").param("month", now.toString()), auth, null).andExpect(status().isOk()));
		JsonNode food = res.get("categories").get(0);
		assertThat(food.get("category").asText()).isEqualTo("FOOD");
		assertThat(food.get("unusual").asBoolean()).isTrue();
		assertThat(res.get("highlights").get(0).asText()).startsWith("Food is unusually high");
		assertThat(res.get("topMerchants").get(0).get("title").asText()).isEqualTo("Swiggy");
		assertThat(res.get("byWeekday")).hasSize(7);
	}
}
