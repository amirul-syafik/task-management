package com.amirul.taskmanagement.task;

public enum TaskStatus {
	PENDING,
	IN_PROGRESS,
	COMPLETED;

	public boolean canTransitionTo(TaskStatus next) {
		return (this == PENDING && next == IN_PROGRESS)
				|| (this == IN_PROGRESS && next == COMPLETED);
	}
}
