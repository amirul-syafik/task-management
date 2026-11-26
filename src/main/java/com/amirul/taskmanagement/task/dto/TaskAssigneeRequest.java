package com.amirul.taskmanagement.task.dto;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonProperty;

/** A null assigneeId explicitly leaves the task unassigned. */
public record TaskAssigneeRequest(@JsonProperty(value = "assigneeId", required = true) UUID assigneeId) {
}
