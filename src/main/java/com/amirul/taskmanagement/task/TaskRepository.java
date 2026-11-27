package com.amirul.taskmanagement.task;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

public interface TaskRepository extends JpaRepository<Task, UUID>, JpaSpecificationExecutor<Task> {
	@Override
	@EntityGraph(attributePaths = {"createdBy", "assignedTo"})
	Page<Task> findAll(Specification<Task> specification, Pageable pageable);

	@Query("select t from Task t where t.id = :taskId and "
			+ "(t.createdBy.id = :userId or t.assignedTo.id = :userId)")
	@EntityGraph(attributePaths = {"createdBy", "assignedTo"})
	Optional<Task> findVisibleByIdForUser(@Param("taskId") UUID taskId, @Param("userId") UUID userId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from Task t where t.id = :taskId")
	Optional<Task> findByIdForUpdate(@Param("taskId") UUID taskId);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("select t from Task t where t.id = :taskId and "
			+ "(t.createdBy.id = :userId or t.assignedTo.id = :userId)")
	Optional<Task> findVisibleByIdForUserForUpdate(@Param("taskId") UUID taskId,
			@Param("userId") UUID userId);

	@Override
	@EntityGraph(attributePaths = {"createdBy", "assignedTo"})
	Optional<Task> findById(UUID id);

	default Page<Task> searchForUser(UUID userId, TaskStatus status, TaskPriority priority,
			Instant dueDateFrom, Instant dueDateTo, Pageable pageable) {
		UUID requiredUserId = Objects.requireNonNull(userId, "userId must not be null");
		Specification<Task> scope = (root, query, criteriaBuilder) -> criteriaBuilder.or(
				criteriaBuilder.equal(root.get("createdBy").get("id"), requiredUserId),
				criteriaBuilder.equal(root.get("assignedTo").get("id"), requiredUserId));
		return findAll(withFilters(scope, status, priority, dueDateFrom, dueDateTo), pageable);
	}

	default Page<Task> searchAllForAdmin(TaskStatus status, TaskPriority priority,
			Instant dueDateFrom, Instant dueDateTo, Pageable pageable) {
		Specification<Task> allTasks = (root, query, criteriaBuilder) -> criteriaBuilder.conjunction();
		return findAll(withFilters(allTasks, status, priority, dueDateFrom, dueDateTo), pageable);
	}

	private static Specification<Task> withFilters(Specification<Task> scope, TaskStatus status,
			TaskPriority priority, Instant dueDateFrom, Instant dueDateTo) {
		return scope
				.and((root, query, criteriaBuilder) -> status == null ? criteriaBuilder.conjunction()
						: criteriaBuilder.equal(root.get("status"), status))
				.and((root, query, criteriaBuilder) -> priority == null ? criteriaBuilder.conjunction()
						: criteriaBuilder.equal(root.get("priority"), priority))
				.and((root, query, criteriaBuilder) -> dueDateFrom == null ? criteriaBuilder.conjunction()
						: criteriaBuilder.greaterThanOrEqualTo(root.get("dueDate"), dueDateFrom))
				.and((root, query, criteriaBuilder) -> dueDateTo == null ? criteriaBuilder.conjunction()
						: criteriaBuilder.lessThanOrEqualTo(root.get("dueDate"), dueDateTo));
	}
}
