package com.amirul.taskmanagement.task.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

class TaskAssigneeRequestTests {

	private final ObjectMapper objectMapper = new ObjectMapper();

	@Test
	void acceptsExplicitNullForUnassignment() throws JacksonException {
		assertThat(objectMapper.readValue("{\"assigneeId\":null}", TaskAssigneeRequest.class).assigneeId())
				.isNull();
	}

	@Test
	void requiresAssigneeIdPropertyToBePresent() {
		assertThatThrownBy(() -> objectMapper.readValue("{\"unknown\":null}", TaskAssigneeRequest.class))
				.isInstanceOf(JacksonException.class);
	}

	@Test
	void acceptsUuidAssignee() throws JacksonException {
		UUID id = UUID.randomUUID();
		assertThat(objectMapper.readValue("{\"assigneeId\":\"" + id + "\"}",
				TaskAssigneeRequest.class).assigneeId()).isEqualTo(id);
	}
}
