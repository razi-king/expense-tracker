package com.example.expensetracker.group;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import com.example.expensetracker.group.GroupDtos.*;
import com.example.expensetracker.security.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

/** Shared expenses. Write endpoints return the whole updated group, so the page re-renders from one response. */
@RestController
@RequestMapping("/api/groups")
@RequiredArgsConstructor
public class GroupController {
	private final GroupService service;
	private final CurrentUser currentUser;

	@GetMapping
	public List<GroupSummary> list() {
		return service.list(currentUser.get());
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public GroupDetail create(@Valid @RequestBody CreateGroupRequest req) {
		return service.create(currentUser.get(), req.name());
	}

	@PostMapping("/demo")
	@ResponseStatus(HttpStatus.CREATED)
	public GroupDetail demo() {
		return service.demo(currentUser.get());
	}

	@PostMapping("/join")
	public GroupDetail join(@Valid @RequestBody JoinRequest req) {
		return service.join(currentUser.get(), req.code());
	}

	@GetMapping("/{id}")
	public GroupDetail detail(@PathVariable Long id) {
		return service.detail(currentUser.get(), id);
	}

	@PostMapping("/{id}/members")
	@ResponseStatus(HttpStatus.CREATED)
	public GroupDetail addGuest(@PathVariable Long id, @Valid @RequestBody AddMemberRequest req) {
		return service.addGuest(currentUser.get(), id, req.name());
	}

	@PostMapping("/{id}/expenses")
	@ResponseStatus(HttpStatus.CREATED)
	public GroupDetail addExpense(@PathVariable Long id, @Valid @RequestBody ExpenseRequest req) {
		return service.addExpense(currentUser.get(), id, req);
	}

	@PutMapping("/{id}/expenses/{expenseId}")
	public GroupDetail updateExpense(@PathVariable Long id, @PathVariable Long expenseId, @Valid @RequestBody ExpenseRequest req) {
		return service.updateExpense(currentUser.get(), id, expenseId, req);
	}

	@DeleteMapping("/{id}/expenses/{expenseId}")
	public GroupDetail deleteExpense(@PathVariable Long id, @PathVariable Long expenseId) {
		return service.deleteExpense(currentUser.get(), id, expenseId);
	}

	@PostMapping("/{id}/settlements")
	@ResponseStatus(HttpStatus.CREATED)
	public GroupDetail settle(@PathVariable Long id, @Valid @RequestBody SettlementRequest req) {
		return service.settle(currentUser.get(), id, req);
	}
}
