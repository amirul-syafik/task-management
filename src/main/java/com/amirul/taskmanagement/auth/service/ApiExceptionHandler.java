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
import com.amirul.taskmanagement.task.service.TaskAssignmentLockedException;
import com.amirul.taskmanagement.task.service.TaskDeletePermissionDeniedException;
import com.amirul.taskmanagement.task.service.CompletedTaskReadOnlyException;
import com.amirul.taskmanagement.task.service.TaskAssigneeRequiredException;
import com.amirul.taskmanagement.task.service.TaskExecutionPermissionDeniedException;
import com.amirul.taskmanagement.user.DuplicateUsernameException;
import com.amirul.taskmanagement.user.InvalidUserQueryException;
import com.amirul.taskmanagement.user.UserManagementForbiddenException;

import jakarta.validation.ConstraintViolationException;

@RestControllerAdvice
public class ApiExceptionHandler {

	@ExceptionHandler(InvalidCredentialsException.class)
	ProblemDetail unauthorized() {
		return problem(HttpStatus.UNAUTHORIZED, "Invalid username or password");
	}

	@ExceptionHandler(InvalidCurrentPasswordException.class)
	ProblemDetail invalidCurrentPassword() {
		return problem(HttpStatus.BAD_REQUEST, "Current password is incorrect", "CURRENT_PASSWORD_INVALID");
	}

	@ExceptionHandler(UnchangedPasswordException.class)
	ProblemDetail unchangedPassword() {
		return problem(HttpStatus.BAD_REQUEST, "Choose a new password that differs from the current password", "PASSWORD_UNCHANGED");
	}

	@ExceptionHandler(PasswordChangeConflictException.class)
	ProblemDetail passwordChangeConflict() {
		return problem(HttpStatus.CONFLICT, "The password was changed by another request; sign in again", "PASSWORD_CHANGE_CONFLICT");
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
		return problem(HttpStatus.BAD_REQUEST, "Task status transition is not permitted", "INVALID_STATUS_TRANSITION");
	}

	@ExceptionHandler(CompletedTaskReadOnlyException.class)
	ProblemDetail completedTaskReadOnly() {
		return problem(HttpStatus.CONFLICT, "Completed tasks are read-only", "TASK_COMPLETED_READ_ONLY");
	}

	@ExceptionHandler(TaskAssigneeRequiredException.class)
	ProblemDetail taskAssigneeRequired() {
		return problem(HttpStatus.CONFLICT, "Assign this task to an employee before starting it", "TASK_ASSIGNEE_REQUIRED");
	}

	@ExceptionHandler(TaskExecutionPermissionDeniedException.class)
	ProblemDetail taskExecutionPermissionDenied() {
		return problem(HttpStatus.FORBIDDEN, "Only the assigned employee or an administrator can change task status", "TASK_EXECUTION_FORBIDDEN");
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
		return problem(HttpStatus.FORBIDDEN, "You are not permitted to assign tasks", "TASK_ASSIGNMENT_FORBIDDEN");
	}

	@ExceptionHandler(TaskAssignmentLockedException.class)
	ProblemDetail taskAssignmentLocked(TaskAssignmentLockedException exception) {
		return problem(HttpStatus.CONFLICT, exception.isCompleted()
				? "Completed tasks cannot be reassigned"
				: "Task assignment is locked because work has started", "TASK_ASSIGNMENT_LOCKED");
	}

	@ExceptionHandler(TaskDeletePermissionDeniedException.class)
	ProblemDetail taskDeletePermissionDenied() {
		return problem(HttpStatus.FORBIDDEN, "You are not permitted to delete this task");
	}

	@ExceptionHandler(UserManagementForbiddenException.class)
	ProblemDetail userManagementForbidden() {
		return problem(HttpStatus.FORBIDDEN, "You are not permitted to manage users");
	}

	@ExceptionHandler(DuplicateUsernameException.class)
	ProblemDetail duplicateUsername() {
		return problem(HttpStatus.CONFLICT, "A user with this username already exists");
	}

	@ExceptionHandler(InvalidUserQueryException.class)
	ProblemDetail invalidUserQuery() {
		return problem(HttpStatus.BAD_REQUEST, "User request parameters are invalid");
	}

	@ExceptionHandler({TaskVersionConflictException.class, OptimisticLockingFailureException.class,
			jakarta.persistence.OptimisticLockException.class})
	ProblemDetail taskVersionConflict() {
		return problem(HttpStatus.CONFLICT, "The task has changed; retrieve the latest version and retry", "TASK_VERSION_CONFLICT");
	}

	@ExceptionHandler(Exception.class)
	ProblemDetail unexpectedError() {
		return problem(HttpStatus.INTERNAL_SERVER_ERROR, "The request could not be completed");
	}

	private ProblemDetail problem(HttpStatus status, String detail) {
		return problem(status, detail, null);
	}

	private ProblemDetail problem(HttpStatus status, String detail, String code) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle(status.getReasonPhrase());
		if (code != null) problem.setProperty("code", code);
		return problem;
	}
}
