package com.example.expensetracker.recurring;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.example.expensetracker.recurring.RecurringService.RuleRequest;
import com.example.expensetracker.recurring.RecurringService.RuleView;
import com.example.expensetracker.security.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/recurring")
@RequiredArgsConstructor
public class RecurringController {
	private final RecurringService service;
	private final CurrentUser currentUser;

	@GetMapping
	public List<RuleView> list() {
		return service.list(currentUser.get());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public RuleView create(@Valid @RequestBody RuleRequest req) {
		return service.create(currentUser.get(), req);
	}

	@PutMapping("/{id}")
	public RuleView update(@PathVariable Long id, @Valid @RequestBody RuleRequest req) {
		return service.update(currentUser.get(), id, req);
	}

	@DeleteMapping("/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable Long id) {
		service.delete(currentUser.get(), id);
	}
}
