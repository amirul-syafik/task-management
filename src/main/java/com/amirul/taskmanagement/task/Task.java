package com.amirul.taskmanagement.task;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.Check;
import org.hibernate.annotations.UuidGenerator;

import com.amirul.taskmanagement.user.User;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

@Entity
@Table(name = "tasks", indexes = {
		@Index(name = "idx_tasks_created_by", columnList = "created_by"),
		@Index(name = "idx_tasks_assigned_to", columnList = "assigned_to"),
		@Index(name = "idx_tasks_status", columnList = "status"),
		@Index(name = "idx_tasks_due_date", columnList = "due_date"),
		@Index(name = "idx_tasks_created_by_status", columnList = "created_by, status"),
		@Index(name = "idx_tasks_assigned_to_status", columnList = "assigned_to, status")
})
@Check(constraints = "btrim(title) <> '' AND status IN ('PENDING', 'IN_PROGRESS', 'COMPLETED') AND priority IN ('LOW', 'MEDIUM', 'HIGH')")
public class Task {

	@Id
	@UuidGenerator
	@Column(nullable = false, updatable = false)
	private UUID id;

	@Column(nullable = false, length = 200)
	private String title;

	@Column(columnDefinition = "text")
	private String description;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private TaskStatus status;

	@Enumerated(EnumType.STRING)
	@Column(nullable = false, length = 20)
	private TaskPriority priority;

	@ManyToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "created_by", nullable = false, foreignKey = @ForeignKey(name = "fk_tasks_created_by"))
	private User createdBy;

	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "assigned_to", foreignKey = @ForeignKey(name = "fk_tasks_assigned_to"))
	private User assignedTo;

	@Column(name = "due_date")
	private Instant dueDate;

	@Column(name = "created_at", nullable = false, updatable = false)
	private Instant createdAt;

	@Column(name = "updated_at", nullable = false)
	private Instant updatedAt;

	@Version
	@Column(nullable = false)
	private long version;

	protected Task() {
	}

	public Task(String title, String description, TaskStatus status, TaskPriority priority,
			User createdBy, User assignedTo, Instant dueDate) {
		this.title = title;
		this.description = description;
		this.status = status;
		this.priority = priority;
		this.createdBy = createdBy;
		this.assignedTo = assignedTo;
		this.dueDate = dueDate;
	}

	@PrePersist
	void onCreate() {
		Instant now = Instant.now();
		createdAt = now;
		updatedAt = now;
	}

	@PreUpdate
	void onUpdate() {
		updatedAt = Instant.now();
	}

	public UUID getId() { return id; }
	public String getTitle() { return title; }
	public String getDescription() { return description; }
	public TaskStatus getStatus() { return status; }
	public TaskPriority getPriority() { return priority; }
	public User getCreatedBy() { return createdBy; }
	public User getAssignedTo() { return assignedTo; }
	public Instant getDueDate() { return dueDate; }
	public Instant getCreatedAt() { return createdAt; }
	public Instant getUpdatedAt() { return updatedAt; }
	public long getVersion() { return version; }

	public void updateDetails(String title, String description, TaskPriority priority, Instant dueDate) {
		this.title = title;
		this.description = description;
		this.priority = priority;
		this.dueDate = dueDate;
	}

	public void assignTo(User assignee) {
		this.assignedTo = assignee;
	}

	public boolean transitionTo(TaskStatus nextStatus) {
		if (!status.canTransitionTo(nextStatus)) {
			return false;
		}
		status = nextStatus;
		return true;
	}
}
