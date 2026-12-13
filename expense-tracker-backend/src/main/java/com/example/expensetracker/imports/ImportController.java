package com.example.expensetracker.imports;

import org.springframework.web.bind.annotation.*;

import com.example.expensetracker.imports.ImportService.CommitRequest;
import com.example.expensetracker.imports.ImportService.CommitResult;
import com.example.expensetracker.imports.ImportService.Preview;
import com.example.expensetracker.imports.ImportService.PreviewRequest;
import com.example.expensetracker.security.CurrentUser;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/imports")
@RequiredArgsConstructor
public class ImportController {
	private final ImportService service;
	private final CurrentUser currentUser;

	/** Reads the CSV and shows what would be imported. Saves nothing. */
	@PostMapping("/preview")
	public Preview preview(@Valid @RequestBody PreviewRequest req) {
		return service.preview(currentUser.get(), req.csv());
	}

	@PostMapping("/commit")
	public CommitResult commit(@Valid @RequestBody CommitRequest req) {
		return service.commit(currentUser.get(), req.rows());
	}
}
