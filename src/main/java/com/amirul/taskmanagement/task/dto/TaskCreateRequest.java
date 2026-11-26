package com.amirul.taskmanagement.task.dto;

import java.time.OffsetDateTime;

import com.amirul.taskmanagement.task.TaskPriority;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TaskCreateRequest(
		@NotBlank @Size(max = 200) String title,
		@Size(max = 10_000) String description,
		@NotNull TaskPriority priority,
		OffsetDateTime dueDate) {
}
