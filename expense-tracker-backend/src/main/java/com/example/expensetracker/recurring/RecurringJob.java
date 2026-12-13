package com.example.expensetracker.recurring;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Runs catch-up for every active rule when the server starts (it may have been asleep
 * for days on a free plan) and then every hour. Each rule runs in its own transaction
 * (a separate bean call, so Spring's @Transactional proxy applies), so one bad rule
 * can't block the others.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecurringJob {
	private final RecurringService service;
	private final RecurringRuleRepository rules;

	@EventListener(ApplicationReadyEvent.class)
	public void onStart() {
		runAll();
	}

	@Scheduled(cron = "0 7 * * * *", zone = "Asia/Kolkata")
	public void hourly() {
		runAll();
	}

	void runAll() {
		int made = 0;
		for (Long id : rules.activeIds()) {
			try {
				made += service.catchUp(id, RecurringService.today());
			} catch (RuntimeException e) {
				log.error("Recurring rule {} failed", id, e);
			}
		}
		if (made > 0) {
			log.info("Recurring catch-up created {} expenses", made);
		}
	}
}
