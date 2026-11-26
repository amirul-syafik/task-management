package com.amirul.taskmanagement.auth.service;

import java.util.List;

import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.BindException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.amirul.taskmanagement.task.service.InvalidTaskQueryException;
import com.amirul.taskmanagement.task.service.InvalidTaskVersionException;
import com.amirul.taskmanagement.task.service.InvalidTaskStatusTransitionException;
import com.amirul.taskmanagement.task.service.TaskAssigneeNotFoundException;
import com.amirul.taskmanagement.task.service.TaskNotFoundException;
import com.amirul.taskmanagement.task.service.TaskPermissionDeniedException;
import com.amirul.taskmanagement.task.service.TaskVersionConflictException;

import jakarta.validation.ConstraintViolationException;

@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(InvalidCredentialsException.class)
	ProblemDetail unauthorized() {
		return problem(HttpStatus.UNAUTHORIZED, "Invalid username or password");
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ProblemDetail invalidRequest(MethodArgumentNotValidException exception) {
		ProblemDetail problem = problem(HttpStatus.BAD_REQUEST, "Request validation failed");
		List<String> fields = exception.getBindingResult().getFieldErrors().stream()
				.map(error -> error.getField())
				.distinct()
				.toList();
		problem.setProperty("invalidFields", fields);
		return problem;
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ProblemDetail unreadableBody() {
		return problem(HttpStatus.BAD_REQUEST, "Request body is invalid");
	}

	@ExceptionHandler({InvalidTaskQueryException.class, InvalidTaskVersionException.class, TypeMismatchException.class,
			BindException.class, ConstraintViolationException.class})
	ProblemDetail invalidParameters() {
		return problem(HttpStatus.BAD_REQUEST, "Request parameters are invalid");
	}

	@ExceptionHandler(InvalidTaskStatusTransitionException.class)
	ProblemDetail invalidTaskStatusTransition() {
		return problem(HttpStatus.BAD_REQUEST, "Task status transition is not permitted");
	}

	@ExceptionHandler(MissingRequestHeaderException.class)
	ProblemDetail missingPrecondition() {
		return problem(HttpStatus.PRECONDITION_REQUIRED, "If-Match header is required");
	}

	@ExceptionHandler(TaskNotFoundException.class)
	ProblemDetail taskNotFound() {
		return problem(HttpStatus.NOT_FOUND, "Task not found");
	}

	@ExceptionHandler(TaskAssigneeNotFoundException.class)
	ProblemDetail assigneeNotFound() {
		return problem(HttpStatus.NOT_FOUND, "Assignee not found");
	}

	@ExceptionHandler(TaskPermissionDeniedException.class)
	ProblemDetail taskPermissionDenied() {
		return problem(HttpStatus.FORBIDDEN, "You are not permitted to assign tasks");
	}

	@ExceptionHandler({TaskVersionConflictException.class, OptimisticLockingFailureException.class,
			jakarta.persistence.OptimisticLockException.class})
	ProblemDetail taskVersionConflict() {
		return problem(HttpStatus.CONFLICT, "The task has changed; retrieve the latest version and retry");
	}

	@ExceptionHandler(Exception.class)
	ProblemDetail unexpectedError() {
		return problem(HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed");
	}

	private ProblemDetail problem(HttpStatus status, String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(status.getReasonPhrase());
		return problem;
	}
}
