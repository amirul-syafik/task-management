package com.amirul.taskmanagement.task.service;

public class TaskNotFoundException extends RuntimeException {

	public TaskNotFoundException() {
		super("Task not found");
	}
}
