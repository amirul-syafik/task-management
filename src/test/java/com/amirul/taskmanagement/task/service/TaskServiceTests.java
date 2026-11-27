package com.amirul.taskmanagement.task.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import com.amirul.taskmanagement.task.Task;
import com.amirul.taskmanagement.task.TaskPriority;
import com.amirul.taskmanagement.task.TaskRepository;
import com.amirul.taskmanagement.task.TaskStatus;
import com.amirul.taskmanagement.task.dto.TaskCreateRequest;
import com.amirul.taskmanagement.task.dto.TaskAssigneeRequest;
import com.amirul.taskmanagement.task.dto.TaskUpdateRequest;
import com.amirul.taskmanagement.task.dto.TaskStatusUpdateRequest;
import com.amirul.taskmanagement.user.User;
import com.amirul.taskmanagement.user.UserRepository;
import com.amirul.taskmanagement.user.UserRole;

class TaskServiceTests {

	private TaskRepository taskRepository;
	private UserRepository userRepository;
	private TaskService taskService;

	@BeforeEach
	void setUp() {
		taskRepository = mock(TaskRepository.class);
		userRepository = mock(UserRepository.class);
		taskService = new TaskService(taskRepository, userRepository);
	}

	@Test
	void createsPendingTaskForAuthenticatedUserWithoutAssignee() {
		UUID actorId = UUID.randomUUID();
		User actor = user(actorId, UserRole.USER);
		when(userRepository.findById(actorId)).thenReturn(Optional.of(actor));
		when(taskRepository.save(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));
		OffsetDateTime dueDate = OffsetDateTime.parse("2027-02-14T12:30:00+08:00");
		TaskCreateRequest request = new TaskCreateRequest("Prepare review", "Collect notes",
				TaskPriority.HIGH, dueDate);

		taskService.createTask(actorId, request);

		var captor = org.mockito.ArgumentCaptor.forClass(Task.class);
		verify(taskRepository).save(captor.capture());
		Task saved = captor.getValue();
		assertThat(saved.getCreatedBy()).isSameAs(actor);
		assertThat(saved.getAssignedTo()).isNull();
		assertThat(saved.getStatus()).isEqualTo(TaskStatus.PENDING);
		assertThat(saved.getPriority()).isEqualTo(TaskPriority.HIGH);
		assertThat(saved.getDueDate()).isEqualTo(dueDate.toInstant());
	}

	@Test
	void userSearchUsesOnlyTheAuthenticatedUsersScopeAndPassesFiltersAndPagination() {
		UUID actorId = UUID.randomUUID();
		User actor = user(actorId, UserRole.USER);
		when(userRepository.findById(actorId)).thenReturn(Optional.of(actor));
		when(taskRepository.searchForUser(eq(actorId), eq(TaskStatus.IN_PROGRESS), eq(TaskPriority.MEDIUM),
				any(Instant.class), any(Instant.class), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of()));
		OffsetDateTime from = OffsetDateTime.parse("2027-02-01T00:00:00Z");
		OffsetDateTime to = OffsetDateTime.parse("2027-02-28T23:59:59Z");

		taskService.listTasks(actorId, TaskStatus.IN_PROGRESS, TaskPriority.MEDIUM,
				from, to, 2, 15, "title,asc");

		verify(taskRepository).searchForUser(eq(actorId), eq(TaskStatus.IN_PROGRESS), eq(TaskPriority.MEDIUM),
				eq(from.toInstant()), eq(to.toInstant()), any(Pageable.class));
		verify(taskRepository, never()).searchAllForAdmin(any(), any(), any(), any(), any());
	}

	@Test
	void adminSearchUsesSeparateAdminWideRepositoryMethod() {
		UUID adminId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.searchAllForAdmin(eq(null), eq(null), eq(null), eq(null), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of()));

		taskService.listTasks(adminId, null, null, null, null, 0, 20, "createdAt,desc");

		verify(taskRepository).searchAllForAdmin(eq(null), eq(null), eq(null), eq(null), any(Pageable.class));
		verify(taskRepository, never()).searchForUser(any(), any(), any(), any(), any(), any());
	}

	@Test
	void invalidPaginationSortAndDueDateRangesAreRejected() {
		UUID userId = UUID.randomUUID();
		User actor = user(userId, UserRole.USER);
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));

		assertThatThrownBy(() -> taskService.listTasks(userId, null, null, null, null, -1, 10, "title,asc"))
				.isInstanceOf(InvalidTaskQueryException.class);
		assertThatThrownBy(() -> taskService.listTasks(userId, null, null, null, null, 0, 0, "title,asc"))
				.isInstanceOf(InvalidTaskQueryException.class);
		assertThatThrownBy(() -> taskService.listTasks(userId, null, null, null, null, 0, -1, "title,asc"))
				.isInstanceOf(InvalidTaskQueryException.class);
		assertThatThrownBy(() -> taskService.listTasks(userId, null, null, null, null, 0, 101, "title,asc"))
				.isInstanceOf(InvalidTaskQueryException.class);
		assertThatThrownBy(() -> taskService.listTasks(userId, null, null, null, null, 1001, 100, "title,asc"))
				.isInstanceOf(InvalidTaskQueryException.class);
		assertThatThrownBy(() -> taskService.listTasks(userId, null, null, null, null,
				Integer.MAX_VALUE, 100, "title,asc"))
				.isInstanceOf(InvalidTaskQueryException.class);
		assertThatThrownBy(() -> taskService.listTasks(userId, null, null, null, null, 0, 10, "createdBy,asc"))
				.isInstanceOf(InvalidTaskQueryException.class);
		assertThatThrownBy(() -> taskService.listTasks(userId, null, null,
				OffsetDateTime.parse("2027-03-01T00:00:00Z"),
				OffsetDateTime.parse("2027-02-01T00:00:00Z"), 0, 10, "title,asc"))
				.isInstanceOf(InvalidTaskQueryException.class);
	}

	@Test
	void acceptsPageZeroAndMaximumPermittedOffset() {
		UUID userId = UUID.randomUUID();
		User actor = user(userId, UserRole.USER);
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));
		when(taskRepository.searchForUser(eq(userId), eq(null), eq(null), eq(null), eq(null), any(Pageable.class)))
				.thenReturn(new PageImpl<>(List.of()));

		taskService.listTasks(userId, null, null, null, null, 0, 20, "createdAt,desc");
		taskService.listTasks(userId, null, null, null, null, 1000, 100, "createdAt,desc");

		var captor = org.mockito.ArgumentCaptor.forClass(Pageable.class);
		verify(taskRepository, org.mockito.Mockito.times(2)).searchForUser(eq(userId), eq(null), eq(null), eq(null),
				eq(null), captor.capture());
		assertThat(captor.getAllValues()).extracting(Pageable::getOffset).containsExactly(0L, 100_000L);
	}

	@Test
	void userCannotRetrieveTaskOutsideCreatorOrAssigneeScope() {
		UUID userId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User actor = user(userId, UserRole.USER);
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));
		when(taskRepository.findVisibleByIdForUser(taskId, userId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.getTask(userId, taskId))
				.isInstanceOf(TaskNotFoundException.class);
		verify(taskRepository, never()).findById(taskId);
	}

	@Test
	void adminRetrievesTaskUsingUnscopedLookup() {
		UUID adminId = UUID.randomUUID();
		UUID creatorId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		User creator = user(creatorId, UserRole.USER);
		Task task = new Task("Visible to admin", null, TaskStatus.PENDING,
				TaskPriority.LOW, creator, null, null);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findById(taskId)).thenReturn(Optional.of(task));

		assertThat(taskService.getTask(adminId, taskId).title()).isEqualTo("Visible to admin");
		verify(taskRepository, never()).findVisibleByIdForUser(taskId, adminId);
	}

	@Test
	void adminCanUpdateAnyTaskAndProtectedTaskStateRemainsUnchanged() {
		UUID adminId = UUID.randomUUID();
		UUID creatorId = UUID.randomUUID();
		UUID assigneeId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		User creator = user(creatorId, UserRole.USER);
		User assignee = user(assigneeId, UserRole.USER);
		Task task = new Task("Old title", "Old description", TaskStatus.IN_PROGRESS,
				TaskPriority.LOW, creator, assignee, null);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));
		when(taskRepository.saveAndFlush(task)).thenReturn(task);
		OffsetDateTime dueDate = OffsetDateTime.parse("2027-03-10T12:00:00+08:00");

		var response = taskService.updateTask(adminId, taskId, 0,
				new TaskUpdateRequest("New title", "New description", TaskPriority.HIGH, dueDate));

		assertThat(response.title()).isEqualTo("New title");
		assertThat(response.description()).isEqualTo("New description");
		assertThat(response.priority()).isEqualTo(TaskPriority.HIGH);
		assertThat(response.dueDate()).isEqualTo(dueDate.toInstant());
		assertThat(task.getCreatedBy()).isSameAs(creator);
		assertThat(task.getAssignedTo()).isSameAs(assignee);
		assertThat(task.getStatus()).isEqualTo(TaskStatus.IN_PROGRESS);
		verify(taskRepository).saveAndFlush(task);
	}

	@Test
	void userCanUpdateOwnOrAssignedTasksOnly() {
		UUID userId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User actor = user(userId, UserRole.USER);
		Task ownTask = new Task("Own", null, TaskStatus.PENDING, TaskPriority.LOW, actor, null, null);
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, userId)).thenReturn(Optional.of(ownTask));
		when(taskRepository.saveAndFlush(ownTask)).thenReturn(ownTask);

		assertThat(taskService.updateTask(userId, taskId, 0,
				new TaskUpdateRequest("Edited own", null, TaskPriority.MEDIUM, null)).title())
				.isEqualTo("Edited own");

		Task assignedTask = new Task("Assigned", null, TaskStatus.PENDING, TaskPriority.LOW,
				user(UUID.randomUUID(), UserRole.USER), actor, null);
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, userId)).thenReturn(Optional.of(assignedTask));
		when(taskRepository.saveAndFlush(assignedTask)).thenReturn(assignedTask);
		assertThat(taskService.updateTask(userId, taskId, 0,
				new TaskUpdateRequest("Edited assigned", null, TaskPriority.MEDIUM, null)).title())
				.isEqualTo("Edited assigned");
	}

	@Test
	void userCannotUpdateUnrelatedOrMissingTask() {
		UUID userId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User actor = user(userId, UserRole.USER);
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, userId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.updateTask(userId, taskId, 0,
				new TaskUpdateRequest("Title", null, TaskPriority.LOW, null)))
				.isInstanceOf(TaskNotFoundException.class);
	}

	@Test
	void staleTaskVersionIsRejectedWithoutSaving() {
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		Task task = mock(Task.class);
		when(task.getVersion()).thenReturn(4L);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));

		assertThatThrownBy(() -> taskService.updateTask(adminId, taskId, 3,
				new TaskUpdateRequest("Title", null, TaskPriority.LOW, null)))
				.isInstanceOf(TaskVersionConflictException.class);
		verify(taskRepository, never()).saveAndFlush(any(Task.class));
	}

	@Test
	void adminCanAssignChangeAndClearAssigneeWithoutChangingCreatorOrStatus() {
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		UUID firstAssigneeId = UUID.randomUUID();
		UUID nextAssigneeId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		User creator = user(UUID.randomUUID(), UserRole.USER);
		User firstAssignee = user(firstAssigneeId, UserRole.ADMIN);
		User nextAssignee = user(nextAssigneeId, UserRole.USER);
		Task task = new Task("Task", null, TaskStatus.PENDING, TaskPriority.LOW, creator, null, null);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(userRepository.findById(firstAssigneeId)).thenReturn(Optional.of(firstAssignee));
		when(userRepository.findById(nextAssigneeId)).thenReturn(Optional.of(nextAssignee));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));
		when(taskRepository.saveAndFlush(task)).thenReturn(task);

		taskService.assignTask(adminId, taskId, 0, new TaskAssigneeRequest(firstAssigneeId));
		assertThat(task.getAssignedTo()).isSameAs(firstAssignee);
		taskService.assignTask(adminId, taskId, 0, new TaskAssigneeRequest(nextAssigneeId));
		assertThat(task.getAssignedTo()).isSameAs(nextAssignee);
		var response = taskService.assignTask(adminId, taskId, 0, new TaskAssigneeRequest(null));

		assertThat(response.assignedTo()).isNull();
		assertThat(task.getCreatedBy()).isSameAs(creator);
		assertThat(task.getStatus()).isEqualTo(TaskStatus.PENDING);
	}

	@Test
	void taskCreatorCanAssignAndMissingAssigneeIsNotFound() {
		UUID userId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User user = user(userId, UserRole.USER);
		when(userRepository.findById(userId)).thenReturn(Optional.of(user));
		Task ownTask = new Task("Own", null, TaskStatus.PENDING, TaskPriority.LOW, user, null, null);
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, userId)).thenReturn(Optional.of(ownTask));
		when(taskRepository.saveAndFlush(ownTask)).thenReturn(ownTask);
		assertThat(taskService.assignTask(userId, taskId, 0, new TaskAssigneeRequest(null)).assignedTo()).isNull();

		UUID adminId = UUID.randomUUID();
		UUID nonexistentAssignee = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		Task task = new Task("Task", null, TaskStatus.PENDING, TaskPriority.LOW, user, null, null);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(userRepository.findById(nonexistentAssignee)).thenReturn(Optional.empty());
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));
		assertThatThrownBy(() -> taskService.assignTask(adminId, taskId, 0,
				new TaskAssigneeRequest(nonexistentAssignee)))
				.isInstanceOf(TaskAssigneeNotFoundException.class);
	}

	@Test
	void creatorCanAssignToThemselfOrAnotherExistingAccount() {
		UUID creatorId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		UUID targetId = UUID.randomUUID();
		User creator = user(creatorId, UserRole.USER);
		User adminTarget = user(targetId, UserRole.ADMIN);
		Task task = new Task("Own", null, TaskStatus.PENDING, TaskPriority.LOW, creator, null, null);
		when(userRepository.findById(creatorId)).thenReturn(Optional.of(creator));
		when(userRepository.findById(targetId)).thenReturn(Optional.of(adminTarget));
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, creatorId)).thenReturn(Optional.of(task));
		when(taskRepository.saveAndFlush(task)).thenReturn(task);

		taskService.assignTask(creatorId, taskId, 0, new TaskAssigneeRequest(creatorId));
		assertThat(task.getAssignedTo()).isSameAs(creator);
		taskService.assignTask(creatorId, taskId, 0, new TaskAssigneeRequest(targetId));
		assertThat(task.getAssignedTo()).isSameAs(adminTarget);
	}

	@Test
	void assignedUserWhoIsNotCreatorCannotReassign() {
		UUID actorId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User actor = user(actorId, UserRole.USER);
		Task task = new Task("Assigned", null, TaskStatus.PENDING, TaskPriority.LOW,
				user(UUID.randomUUID(), UserRole.USER), actor, null);
		when(userRepository.findById(actorId)).thenReturn(Optional.of(actor));
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, actorId)).thenReturn(Optional.of(task));

		assertThatThrownBy(() -> taskService.assignTask(actorId, taskId, 0, new TaskAssigneeRequest(null)))
				.isInstanceOf(TaskPermissionDeniedException.class);
		verify(taskRepository, never()).saveAndFlush(any(Task.class));
	}

	@Test
	void assignmentIsLockedForEveryRoleAfterWorkStartsOrCompletes() {
		UUID adminId = UUID.randomUUID();
		UUID creatorId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		User creator = user(creatorId, UserRole.USER);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(userRepository.findById(creatorId)).thenReturn(Optional.of(creator));
		for (TaskStatus status : List.of(TaskStatus.IN_PROGRESS, TaskStatus.COMPLETED)) {
			for (User actor : List.of(admin, creator)) {
				UUID taskId = UUID.randomUUID();
				Task task = new Task("Locked", null, status, TaskPriority.LOW, creator, null, null);
				when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));
				when(taskRepository.findVisibleByIdForUserForUpdate(taskId, creatorId)).thenReturn(Optional.of(task));
				assertThatThrownBy(() -> taskService.assignTask(actor.getId(), taskId, 0,
						new TaskAssigneeRequest(UUID.randomUUID())))
						.isInstanceOf(status == TaskStatus.COMPLETED
								? CompletedTaskReadOnlyException.class : TaskAssignmentLockedException.class);
			}
		}
		verify(taskRepository, never()).saveAndFlush(any(Task.class));
	}

	@Test
	void staleVersionPreventsAssignmentMutation() {
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		Task task = new Task("Pending", null, TaskStatus.PENDING, TaskPriority.LOW, admin, null, null);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));

		assertThatThrownBy(() -> taskService.assignTask(adminId, taskId, 2, new TaskAssigneeRequest(null)))
				.isInstanceOf(TaskVersionConflictException.class);
		verify(taskRepository, never()).saveAndFlush(any(Task.class));
	}

	@Test
	void adminAssignmentOfMissingTaskReturnsNotFound() {
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.assignTask(adminId, taskId, 0, new TaskAssigneeRequest(null)))
				.isInstanceOf(TaskNotFoundException.class);
	}

	@Test
	void adminAndAuthorizedUserCanChangeTaskStatus() {
		UUID adminId = UUID.randomUUID();
		UUID userId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		UUID legacyTaskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		User actor = user(userId, UserRole.USER);
		Task adminTask = new Task("Admin task", null, TaskStatus.PENDING, TaskPriority.LOW, actor, null, null);
		Task userTask = new Task("User task", null, TaskStatus.IN_PROGRESS, TaskPriority.LOW, actor, null, null);
		Task legacyUnassignedTask = new Task("Legacy task", null, TaskStatus.IN_PROGRESS, TaskPriority.LOW, actor, null, null);
		adminTask.assignTo(admin);
		userTask.assignTo(actor);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(adminTask));
		when(taskRepository.findByIdForUpdate(legacyTaskId)).thenReturn(Optional.of(legacyUnassignedTask));
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, userId)).thenReturn(Optional.of(userTask));
		when(taskRepository.saveAndFlush(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

		assertThat(taskService.changeTaskStatus(adminId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.IN_PROGRESS)).status()).isEqualTo(TaskStatus.IN_PROGRESS);
		assertThat(taskService.changeTaskStatus(userId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.COMPLETED)).status()).isEqualTo(TaskStatus.COMPLETED);
		var completedLegacy = taskService.changeTaskStatus(adminId, legacyTaskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.COMPLETED));
		assertThat(completedLegacy.status()).isEqualTo(TaskStatus.COMPLETED);
		assertThat(completedLegacy.assignedTo()).isNull();
	}

	@Test
	void acceptsOnlyTheTwoApprovedStatusTransitions() {
		UUID adminId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.saveAndFlush(any(Task.class))).thenAnswer(invocation -> invocation.getArgument(0));

		TaskStatus[][] permitted = {
				{TaskStatus.PENDING, TaskStatus.IN_PROGRESS},
				{TaskStatus.IN_PROGRESS, TaskStatus.COMPLETED}
		};
		for (TaskStatus[] transition : permitted) {
			UUID taskId = UUID.randomUUID();
			Task task = new Task("Allowed", null, transition[0], TaskPriority.LOW, admin, admin, null);
			when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));

			TaskStatus changed = taskService.changeTaskStatus(adminId, taskId, 0,
					new TaskStatusUpdateRequest(transition[1])).status();
			assertThat(changed).isEqualTo(transition[1]);
		}

		for (TaskStatus current : TaskStatus.values()) {
			for (TaskStatus next : TaskStatus.values()) {
				if (current.canTransitionTo(next)) {
					continue;
				}
				UUID taskId = UUID.randomUUID();
				Task task = new Task("Rejected", null, current, TaskPriority.LOW, admin, null, null);
				when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));

				Class<? extends RuntimeException> expected = current == TaskStatus.COMPLETED
						? CompletedTaskReadOnlyException.class : InvalidTaskStatusTransitionException.class;
				assertThatThrownBy(() -> taskService.changeTaskStatus(adminId, taskId, 0,
						new TaskStatusUpdateRequest(next)))
						.isInstanceOf(expected);
				assertThat(task.getStatus()).isEqualTo(current);
				verify(taskRepository, never()).saveAndFlush(task);
			}
		}
	}

	@Test
	void userCannotChangeUnrelatedOrMissingTaskStatus() {
		UUID userId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User actor = user(userId, UserRole.USER);
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, userId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.changeTaskStatus(userId, taskId, 0,
				new TaskStatusUpdateRequest(TaskStatus.IN_PROGRESS)))
				.isInstanceOf(TaskNotFoundException.class);
		verify(taskRepository, never()).findById(taskId);
	}

	@Test
	void staleStatusVersionIsRejectedWithoutPersistingTheTransition() {
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		Task task = mock(Task.class);
		when(task.getVersion()).thenReturn(8L);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));

		assertThatThrownBy(() -> taskService.changeTaskStatus(adminId, taskId, 7,
				new TaskStatusUpdateRequest(TaskStatus.COMPLETED)))
				.isInstanceOf(TaskVersionConflictException.class);
		verify(taskRepository, never()).saveAndFlush(any(Task.class));
	}

	@Test
	void adminCanDeleteAnyTaskAndFlushesTheVersionedDelete() {
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		Task task = new Task("Other user's task", null, TaskStatus.PENDING, TaskPriority.LOW,
				user(UUID.randomUUID(), UserRole.USER), null, null);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));

		taskService.deleteTask(adminId, taskId, 0);

		verify(taskRepository).delete(task);
		verify(taskRepository).flush();
	}

	@Test
	void userCanDeleteOwnTaskButAssigneeCannotDeleteWithoutCreatorRelationship() {
		UUID userId = UUID.randomUUID();
		UUID ownTaskId = UUID.randomUUID();
		UUID assignedTaskId = UUID.randomUUID();
		User actor = user(userId, UserRole.USER);
		Task ownTask = new Task("Own", null, TaskStatus.PENDING, TaskPriority.LOW, actor, null, null);
		Task assignedTask = new Task("Assigned", null, TaskStatus.PENDING, TaskPriority.LOW,
				user(UUID.randomUUID(), UserRole.USER), actor, null);
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));
		when(taskRepository.findVisibleByIdForUserForUpdate(ownTaskId, userId)).thenReturn(Optional.of(ownTask));
		when(taskRepository.findVisibleByIdForUserForUpdate(assignedTaskId, userId)).thenReturn(Optional.of(assignedTask));

		taskService.deleteTask(userId, ownTaskId, 0);
		assertThatThrownBy(() -> taskService.deleteTask(userId, assignedTaskId, 0))
				.isInstanceOf(TaskDeletePermissionDeniedException.class);

		verify(taskRepository).delete(ownTask);
		verify(taskRepository, never()).delete(assignedTask);
		verify(taskRepository, never()).findById(ownTaskId);
		verify(taskRepository, never()).findById(assignedTaskId);
	}

	@Test
	void userCannotDeleteUnrelatedOrMissingTask() {
		UUID userId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User actor = user(userId, UserRole.USER);
		when(userRepository.findById(userId)).thenReturn(Optional.of(actor));
		when(taskRepository.findVisibleByIdForUserForUpdate(taskId, userId)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> taskService.deleteTask(userId, taskId, 0))
				.isInstanceOf(TaskNotFoundException.class);
		verify(taskRepository, never()).delete(any(Task.class));
		verify(taskRepository, never()).flush();
	}

	@Test
	void nonexistentTaskAndStaleVersionDoNotDeleteAnything() {
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		Task task = mock(Task.class);
		when(task.getVersion()).thenReturn(5L);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));
		assertThatThrownBy(() -> taskService.deleteTask(adminId, taskId, 4))
				.isInstanceOf(TaskVersionConflictException.class);
		verify(taskRepository, never()).delete(any(Task.class));

		UUID missingId = UUID.randomUUID();
		when(taskRepository.findByIdForUpdate(missingId)).thenReturn(Optional.empty());
		assertThatThrownBy(() -> taskService.deleteTask(adminId, missingId, 0))
				.isInstanceOf(TaskNotFoundException.class);
	}

	@Test
	void concurrentDeleteOptimisticLockFailureIsNotSwallowed() {
		UUID adminId = UUID.randomUUID();
		UUID taskId = UUID.randomUUID();
		User admin = user(adminId, UserRole.ADMIN);
		Task task = new Task("Task", null, TaskStatus.PENDING, TaskPriority.LOW, admin, null, null);
		when(userRepository.findById(adminId)).thenReturn(Optional.of(admin));
		when(taskRepository.findByIdForUpdate(taskId)).thenReturn(Optional.of(task));
		org.mockito.Mockito.doThrow(new ObjectOptimisticLockingFailureException(Task.class, taskId))
				.when(taskRepository).flush();

		assertThatThrownBy(() -> taskService.deleteTask(adminId, taskId, 0))
				.isInstanceOf(ObjectOptimisticLockingFailureException.class);
		verify(taskRepository).delete(task);
		verify(taskRepository).flush();
	}

	private User user(UUID id, UserRole role) {
		User user = mock(User.class);
		when(user.getId()).thenReturn(id);
		when(user.getRole()).thenReturn(role);
		return user;
	}
}