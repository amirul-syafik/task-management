package com.amirul.taskmanagement.task.service;

public class InvalidTaskQueryException extends RuntimeException {

	public InvalidTaskQueryException() {
		super("Task search parameters are invalid");
	}
}
