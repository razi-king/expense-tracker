package com.example.expensetracker.common;

/** A request that's well-formed but can't be honoured (mapped to 400 with this message). */
public class BadRequestException extends RuntimeException {
	public BadRequestException(String message) {
		super(message);
	}
}
