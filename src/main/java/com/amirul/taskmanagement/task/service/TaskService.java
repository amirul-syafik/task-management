package com.amirul.taskmanagement.task.service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.amirul.taskmanagement.task.Task;
import com.amirul.taskmanagement.task.TaskPriority;
import com.amirul.taskmanagement.task.TaskRepository;
import com.amirul.taskmanagement.task.TaskStatus;
import com.amirul.taskmanagement.task.dto.TaskCreateRequest;
import com.amirul.taskmanagement.task.dto.TaskAssigneeRequest;
import com.amirul.taskmanagement.task.dto.TaskResponse;
import com.amirul.taskmanagement.task.dto.TaskUpdateRequest;
import com.amirul.taskmanagement.task.dto.TaskStatusUpdateRequest;
import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;
import com.amirul.taskmanagement.user.UserRole;

@Service
public class TaskService {

	private static final int MAX_PAGE_SIZE = 100;
	private static final long MAX_PAGE_OFFSET = 100_000L;
	private static final String DEFAULT_SORT = "createdAt,desc";
	private static final Set<String> ALLOWED_SORT_FIELDS = Set.of(
			"id", "title", "status", "priority", "dueDate", "createdAt", "updatedAt");

	private final TaskRepository taskRepository;
	private final UserRepository userRepository;

	public TaskService(TaskRepository taskRepository, UserRepository userRepository) {
		this.taskRepository = taskRepository;
		this.userRepository = userRepository;
	}

	@Transactional
	public TaskResponse createTask(UUID authenticatedUserId, TaskCreateRequest request) {
		User creator = findAuthenticatedUser(authenticatedUserId);
		Task task = new Task(request.title(), request.description(), TaskStatus.PENDING,
				request.priority(), creator, null,
				request.dueDate() == null ? null : request.dueDate().toInstant());
		return TaskResponse.from(taskRepository.save(task));
	}

	@Transactional(readOnly = true)
	public Page<TaskResponse> listTasks(UUID authenticatedUserId, TaskStatus status, TaskPriority priority,
			OffsetDateTime dueDateFrom, OffsetDateTime dueDateTo, int page, int size, String sortExpression) {
		User actor = findAuthenticatedUser(authenticatedUserId);
		if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
			throw new InvalidTaskQueryException();
		}
		long offset = (long) page * size;
		if (offset > MAX_PAGE_OFFSET) {
			throw new InvalidTaskQueryException();
		}
		Instant from = dueDateFrom == null ? null : dueDateFrom.toInstant();
		Instant to = dueDateTo == null ? null : dueDateTo.toInstant();
		if (from != null && to != null && from.isAfter(to)) {
			throw new InvalidTaskQueryException();
		}

		PageRequest pageable = PageRequest.of(page, size, parseSort(sortExpression));
		Page<Task> tasks = actor.getRole() == UserRole.ADMIN
				? taskRepository.searchAllForAdmin(status, priority, from, to, pageable)
				: taskRepository.searchForUser(actor.getId(), status, priority, from, to, pageable);
		return tasks.map(TaskResponse::from);
	}

	@Transactional(readOnly = true)
	public TaskResponse getTask(UUID authenticatedUserId, UUID taskId) {
		User actor = findAuthenticatedUser(authenticatedUserId);
		Task task = actor.getRole() == UserRole.ADMIN
				? taskRepository.findById(taskId).orElseThrow(TaskNotFoundException::new)
				: taskRepository.findVisibleByIdForUser(taskId, actor.getId())
						.orElseThrow(TaskNotFoundException::new);
		return TaskResponse.from(task);
	}

	@Transactional
	public TaskResponse updateTask(UUID authenticatedUserId, UUID taskId, long expectedVersion,
			TaskUpdateRequest request) {
		User actor = findAuthenticatedUser(authenticatedUserId);
		Task task = findTaskForActorForUpdate(actor, taskId);
		ensureNotCompleted(task);
		checkVersion(task, expectedVersion);
		task.updateDetails(request.title(), request.description(), request.priority(),
				request.dueDate() == null ? null : request.dueDate().toInstant());
		return TaskResponse.from(taskRepository.saveAndFlush(task));
	}

	@Transactional
	public TaskResponse assignTask(UUID authenticatedUserId, UUID taskId, long expectedVersion,
			TaskAssigneeRequest request) {
		User actor = findAuthenticatedUser(authenticatedUserId);
		Task task = actor.getRole() == UserRole.ADMIN
				? taskRepository.findByIdForUpdate(taskId).orElseThrow(TaskNotFoundException::new)
				: taskRepository.findVisibleByIdForUserForUpdate(taskId, actor.getId())
						.orElseThrow(TaskNotFoundException::new);
		ensureNotCompleted(task);
		boolean creator = task.getCreatedBy().getId().equals(actor.getId());
		if (actor.getRole() != UserRole.ADMIN && !creator) {
			throw new TaskPermissionDeniedException();
		}
		if (task.getStatus() != TaskStatus.PENDING) {
			throw new TaskAssignmentLockedException(task.getStatus() == TaskStatus.COMPLETED);
		}
		checkVersion(task, expectedVersion);
		User assignee = request.assigneeId() == null ? null
				: userRepository.findById(request.assigneeId()).orElseThrow(TaskAssigneeNotFoundException::new);
		task.assignTo(assignee);
		return TaskResponse.from(taskRepository.saveAndFlush(task));
	}

	@Transactional
	public TaskResponse changeTaskStatus(UUID authenticatedUserId, UUID taskId, long expectedVersion,
			TaskStatusUpdateRequest request) {
		User actor = findAuthenticatedUser(authenticatedUserId);
		Task task = findTaskForActorForUpdate(actor, taskId);
		ensureNotCompleted(task);
		checkVersion(task, expectedVersion);
		if (request.status() == TaskStatus.IN_PROGRESS && task.getStatus() == TaskStatus.PENDING) {
			if (task.getAssignedTo() == null) {
				throw new TaskAssigneeRequiredException();
			}
			if (!isAdmin(actor) && !task.getAssignedTo().getId().equals(actor.getId())) {
				throw new TaskExecutionPermissionDeniedException();
			}
		} else if (request.status() == TaskStatus.COMPLETED && task.getStatus() == TaskStatus.IN_PROGRESS
				&& !isAdmin(actor) && (task.getAssignedTo() == null
						|| !task.getAssignedTo().getId().equals(actor.getId()))) {
			throw new TaskExecutionPermissionDeniedException();
		}
		if (!task.transitionTo(request.status())) {
			throw new InvalidTaskStatusTransitionException();
		}
		return TaskResponse.from(taskRepository.saveAndFlush(task));
	}

	@Transactional
	public void deleteTask(UUID authenticatedUserId, UUID taskId, long expectedVersion) {
		User actor = findAuthenticatedUser(authenticatedUserId);
		Task task = findTaskForActorForUpdate(actor, taskId);
		ensureNotCompleted(task);
		if (task.getStatus() == TaskStatus.IN_PROGRESS && !isAdmin(actor)) {
			throw new TaskDeletePermissionDeniedException();
		}
		if (task.getStatus() == TaskStatus.PENDING && !isAdmin(actor)
				&& !task.getCreatedBy().getId().equals(actor.getId())) {
			throw new TaskDeletePermissionDeniedException();
		}
		checkVersion(task, expectedVersion);
		taskRepository.delete(task);
		taskRepository.flush();
	}

	private Task findTaskForActorForUpdate(User actor, UUID taskId) {
		return actor.getRole() == UserRole.ADMIN
				? taskRepository.findByIdForUpdate(taskId).orElseThrow(TaskNotFoundException::new)
				: taskRepository.findVisibleByIdForUserForUpdate(taskId, actor.getId())
						.orElseThrow(TaskNotFoundException::new);
	}

	private boolean isAdmin(User actor) {
		return actor.getRole() == UserRole.ADMIN;
	}

	private void ensureNotCompleted(Task task) {
		if (task.getStatus() == TaskStatus.COMPLETED) {
			throw new CompletedTaskReadOnlyException();
		}
	}


	private void checkVersion(Task task, long expectedVersion) {
		if (task.getVersion() != expectedVersion) {
			throw new TaskVersionConflictException();
		}
	}

	private User findAuthenticatedUser(UUID authenticatedUserId) {
		return userRepository.findById(authenticatedUserId)
				.orElseThrow(() -> new AuthenticationServiceException("Authenticated account is unavailable"));
	}

	private Sort parseSort(String sortExpression) {
		String expression = sortExpression == null || sortExpression.isBlank() ? DEFAULT_SORT : sortExpression;
		String[] parts = expression.split(",", -1);
		if (parts.length != 2) {
			throw new InvalidTaskQueryException();
		}
		String field = parts[0].trim();
		if (!ALLOWED_SORT_FIELDS.contains(field)) {
			throw new InvalidTaskQueryException();
		}
		try {
			return Sort.by(Sort.Direction.fromString(parts[1].trim()), field);
		} catch (IllegalArgumentException exception) {
			throw new InvalidTaskQueryException();
		}
	}
}
