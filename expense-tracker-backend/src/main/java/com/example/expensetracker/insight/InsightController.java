package com.example.expensetracker.insight;

import java.time.YearMonth;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.example.expensetracker.insight.InsightService.Insights;
import com.example.expensetracker.recurring.RecurringService;
import com.example.expensetracker.security.CurrentUser;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/insights")
@RequiredArgsConstructor
public class InsightController {
	private final InsightService service;
	private final CurrentUser currentUser;

	@GetMapping
	public Insights insights(@RequestParam(required = false) YearMonth month) {
		return service.insights(currentUser.get(), month != null ? month : YearMonth.from(RecurringService.today()));
	}
}
