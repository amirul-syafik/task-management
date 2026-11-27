package com.amirul.taskmanagement.task.service;

public class TaskAssignmentLockedException extends RuntimeException {
	private final boolean completed;

	public TaskAssignmentLockedException(boolean completed) {
		this.completed = completed;
	}

	public boolean isCompleted() {
		return completed;
	}
}
