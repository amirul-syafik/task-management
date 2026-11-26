package com.amirul.taskmanagement.task.dto;

import com.amirul.taskmanagement.task.TaskStatus;

import jakarta.validation.constraints.NotNull;

public record TaskStatusUpdateRequest(@NotNull TaskStatus status) {
}
