package com.amirul.taskmanagement.task.dto;

import java.time.Instant;
import java.util.UUID;

import com.amirul.taskmanagement.task.Task;
import com.amirul.taskmanagement.task.TaskPriority;
import com.amirul.taskmanagement.task.TaskStatus;

public record TaskResponse(
		UUID id,
		String title,
		String description,
		TaskStatus status,
		TaskPriority priority,
		UUID createdBy,
		UUID assignedTo,
		Instant dueDate,
		Instant createdAt,
		Instant updatedAt,
		long version) {

	public static TaskResponse from(Task task) {
		return new TaskResponse(task.getId(), task.getTitle(), task.getDescription(), task.getStatus(),
				task.getPriority(), task.getCreatedBy().getId(),
				task.getAssignedTo() == null ? null : task.getAssignedTo().getId(),
				task.getDueDate(), task.getCreatedAt(), task.getUpdatedAt(), task.getVersion());
	}
}
