package com.amirul.taskmanagement.task.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.amirul.taskmanagement.task.TaskPriority;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;

class TaskCreateRequestValidationTests {

	private static ValidatorFactory validatorFactory;
	private static Validator validator;

	@BeforeAll
	static void createValidator() {
		validatorFactory = Validation.buildDefaultValidatorFactory();
		validator = validatorFactory.getValidator();
	}

	@AfterAll
	static void closeValidator() {
		validatorFactory.close();
	}

	@Test
	void permitsNullOrMaximumLengthDescription() {
		assertThat(validator.validate(new TaskCreateRequest("Task", null, TaskPriority.LOW, null))).isEmpty();
		assertThat(validator.validate(new TaskCreateRequest("Task", "x".repeat(10_000),
				TaskPriority.LOW, null))).isEmpty();
	}

	@Test
	void rejectsDescriptionLongerThanTenThousandCharacters() {
		Set<?> violations = validator.validate(new TaskCreateRequest("Task", "x".repeat(10_001),
				TaskPriority.LOW, null));

		assertThat(violations).hasSize(1);
		assertThat(violations.iterator().next().toString()).contains("description");
	}
}
