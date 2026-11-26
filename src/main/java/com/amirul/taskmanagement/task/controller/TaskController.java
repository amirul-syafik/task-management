package com.amirul.taskmanagement.task.controller;

import java.net.URI;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.amirul.taskmanagement.task.TaskPriority;
import com.amirul.taskmanagement.task.TaskStatus;
import com.amirul.taskmanagement.task.dto.TaskCreateRequest;
import com.amirul.taskmanagement.task.dto.TaskAssigneeRequest;
import com.amirul.taskmanagement.task.dto.TaskResponse;
import com.amirul.taskmanagement.task.dto.TaskUpdateRequest;
import com.amirul.taskmanagement.task.dto.TaskStatusUpdateRequest;
import com.amirul.taskmanagement.task.service.InvalidTaskVersionException;
import com.amirul.taskmanagement.task.service.TaskService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

	private final TaskService taskService;

	public TaskController(TaskService taskService) {
		this.taskService = taskService;
	}

	@PostMapping
	public ResponseEntity<TaskResponse> createTask(@Valid @RequestBody TaskCreateRequest request,
			@AuthenticationPrincipal Jwt jwt) {
		TaskResponse created = taskService.createTask(userId(jwt), request);
		return ResponseEntity.created(URI.create("/api/v1/tasks/" + created.id())).body(created);
	}

	@GetMapping
	public Page<TaskResponse> listTasks(
			@AuthenticationPrincipal Jwt jwt,
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(defaultValue = "createdAt,desc") String sort,
			@RequestParam(required = false) TaskStatus status,
			@RequestParam(required = false) TaskPriority priority,
			@RequestParam(required = false) OffsetDateTime dueDateFrom,
			@RequestParam(required = false) OffsetDateTime dueDateTo) {
		return taskService.listTasks(userId(jwt), status, priority, dueDateFrom, dueDateTo,
				page, size, sort);
	}

	@GetMapping("/{id}")
	public TaskResponse getTask(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
		return taskService.getTask(userId(jwt), id);
	}

	@PutMapping("/{id}")
	public ResponseEntity<TaskResponse> updateTask(@PathVariable UUID id,
			@Valid @RequestBody TaskUpdateRequest request,
			@RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
			@AuthenticationPrincipal Jwt jwt) {
		TaskResponse updated = taskService.updateTask(userId(jwt), id, expectedVersion(ifMatch), request);
		return ResponseEntity.ok().header(HttpHeaders.ETAG, etag(updated.version())).body(updated);
	}

	@PatchMapping("/{id}/assignee")
	public ResponseEntity<TaskResponse> assignTask(@PathVariable UUID id,
			@RequestBody TaskAssigneeRequest request,
			@RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
			@AuthenticationPrincipal Jwt jwt) {
		TaskResponse updated = taskService.assignTask(userId(jwt), id, expectedVersion(ifMatch), request);
		return ResponseEntity.ok().header(HttpHeaders.ETAG, etag(updated.version())).body(updated);
	}

	@PatchMapping("/{id}/status")
	public ResponseEntity<TaskResponse> changeTaskStatus(@PathVariable UUID id,
			@Valid @RequestBody TaskStatusUpdateRequest request,
			@RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
			@AuthenticationPrincipal Jwt jwt) {
		TaskResponse updated = taskService.changeTaskStatus(userId(jwt), id, expectedVersion(ifMatch), request);
		return ResponseEntity.ok().header(HttpHeaders.ETAG, etag(updated.version())).body(updated);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deleteTask(@PathVariable UUID id,
			@RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
			@AuthenticationPrincipal Jwt jwt) {
		taskService.deleteTask(userId(jwt), id, expectedVersion(ifMatch));
		return ResponseEntity.noContent().build();
	}

	private long expectedVersion(String ifMatch) {
		String tag = ifMatch == null ? "" : ifMatch.trim();
		if (tag.length() < 3 || tag.charAt(0) != '"' || tag.charAt(tag.length() - 1) != '"') {
			throw new InvalidTaskVersionException();
		}
		try {
			long version = Long.parseLong(tag.substring(1, tag.length() - 1));
			if (version < 0) {
				throw new InvalidTaskVersionException();
			}
			return version;
		} catch (NumberFormatException exception) {
			throw new InvalidTaskVersionException();
		}
	}

	private String etag(long version) {
		return "\"" + version + "\"";
	}

	private UUID userId(Jwt jwt) {
		return UUID.fromString(jwt.getSubject());
	}
}
