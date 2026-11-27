package com.amirul.taskmanagement.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.amirul.taskmanagement.task.Task;
import com.amirul.taskmanagement.task.TaskPriority;
import com.amirul.taskmanagement.task.TaskRepository;
import com.amirul.taskmanagement.task.TaskStatus;
import com.amirul.taskmanagement.task.dto.TaskAssigneeRequest;
import com.amirul.taskmanagement.task.dto.TaskStatusUpdateRequest;
import com.amirul.taskmanagement.task.dto.TaskUpdateRequest;
import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;
import com.amirul.taskmanagement.user.UserRole;

class TaskLifecycleServiceTests {
	private TaskRepository tasks;
	private UserRepository users;
	private TaskService service;

	@BeforeEach
	void setUp() {
		tasks = mock(TaskRepository.class);
		users = mock(UserRepository.class);
		service = new TaskService(tasks, users);
	}

	@Test
	void onlyTheAssigneeOrAdminCanStartAndCompleteAndAnAssigneeIsRequired() {
		UUID creatorId = UUID.randomUUID();
		UUID assigneeId = UUID.randomUUID();
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User creator = user(creatorId, UserRole.USER);
		User assignee = user(assigneeId, UserRole.USER);
		User admin = user(adminId, UserRole.ADMIN);
		Task unassigned = task(TaskStatus.PENDING, creator, null);
		Task assigned = task(TaskStatus.PENDING, creator, assignee);
		when(users.findById(creatorId)).thenReturn(Optional.of(creator));
		when(users.findById(assigneeId)).thenReturn(Optional.of(assignee));
		when(users.findById(adminId)).thenReturn(Optional.of(admin));
		when(tasks.findVisibleByIdForUserForUpdate(taskId, creatorId))
				.thenReturn(Optional.of(unassigned), Optional.of(assigned), Optional.of(assigned));
		when(tasks.findVisibleByIdForUserForUpdate(taskId, assigneeId)).thenReturn(Optional.of(assigned));
		when(tasks.saveAndFlush(any(Task.class))).thenAnswer(call -> call.getArgument(0));

		assertThatThrownBy(() -> service.changeTaskStatus(creatorId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.IN_PROGRESS)))
				.isInstanceOf(TaskAssigneeRequiredException.class);
		assertThatThrownBy(() -> service.changeTaskStatus(creatorId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.IN_PROGRESS)))
				.isInstanceOf(TaskExecutionPermissionDeniedException.class);
		assertThat(service.changeTaskStatus(assigneeId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.IN_PROGRESS)).status()).isEqualTo(TaskStatus.IN_PROGRESS);
		assertThatThrownBy(() -> service.changeTaskStatus(creatorId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.COMPLETED)))
				.isInstanceOf(TaskExecutionPermissionDeniedException.class);
		assertThat(service.changeTaskStatus(assigneeId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.COMPLETED)).status()).isEqualTo(TaskStatus.COMPLETED);
	}

	@Test
	void completedTaskIsImmutableEvenForAdminAndAssignmentCannotChangeAfterStart() {
		UUID adminId = UUID.randomUUID();
		UUID creatorId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		User creator = user(creatorId, UserRole.USER);
		when(users.findById(adminId)).thenReturn(Optional.of(admin));
		when(users.findById(creatorId)).thenReturn(Optional.of(creator));
		when(tasks.findByIdForUpdate(taskId)).thenReturn(Optional.of(task(TaskStatus.COMPLETED, creator, creator)));

		assertThatThrownBy(() -> service.updateTask(adminId, taskId, 0,
				new TaskUpdateRequest("changed", null, TaskPriority.HIGH, null)))
				.isInstanceOf(CompletedTaskReadOnlyException.class);
		assertThatThrownBy(() -> service.assignTask(adminId, taskId, 0, new TaskAssigneeRequest(null)))
				.isInstanceOf(CompletedTaskReadOnlyException.class);
		assertThatThrownBy(() -> service.changeTaskStatus(adminId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.IN_PROGRESS)))
				.isInstanceOf(CompletedTaskReadOnlyException.class);
		assertThatThrownBy(() -> service.deleteTask(adminId, taskId, 0))
				.isInstanceOf(CompletedTaskReadOnlyException.class);
		verify(tasks, never()).saveAndFlush(any(Task.class));
		verify(tasks, never()).delete(any(Task.class));
	}

	@Test
	void assignmentOnlyAllowedForPendingTaskAndDeleteRulesDependOnLifecycle() {
		UUID creatorId = UUID.randomUUID();
		UUID assigneeId = UUID.randomUUID();
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User creator = user(creatorId, UserRole.USER);
		User assignee = user(assigneeId, UserRole.USER);
		User admin = user(adminId, UserRole.ADMIN);
		when(users.findById(creatorId)).thenReturn(Optional.of(creator));
		when(users.findById(assigneeId)).thenReturn(Optional.of(assignee));
		when(users.findById(adminId)).thenReturn(Optional.of(admin));
		when(tasks.findVisibleByIdForUserForUpdate(taskId, creatorId)).thenReturn(Optional.of(task(TaskStatus.IN_PROGRESS, creator, assignee)));
		when(tasks.findVisibleByIdForUserForUpdate(taskId, assigneeId)).thenReturn(Optional.of(task(TaskStatus.PENDING, creator, assignee)));
		when(tasks.findByIdForUpdate(taskId)).thenReturn(Optional.of(task(TaskStatus.IN_PROGRESS, creator, assignee)));

		assertThatThrownBy(() -> service.assignTask(creatorId, taskId, 0, new TaskAssigneeRequest(null)))
				.isInstanceOf(TaskAssignmentLockedException.class);
		assertThatThrownBy(() -> service.deleteTask(creatorId, taskId, 0))
				.isInstanceOf(TaskDeletePermissionDeniedException.class);
		service.deleteTask(adminId, taskId, 0);
		assertThatThrownBy(() -> service.deleteTask(assigneeId, taskId, 0))
				.isInstanceOf(TaskDeletePermissionDeniedException.class);
	}

	private Task task(TaskStatus status, User creator, User assignee) {
		return new Task("Task", null, status, TaskPriority.MEDIUM, creator, assignee, null);
	}

	private User user(UUID id, UserRole role) {
		User user = mock(User.class);
		when(user.getId()).thenReturn(id);
		when(user.getRole()).thenReturn(role);
		return user;
	}
}
