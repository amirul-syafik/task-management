import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule, Validators } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { AssignableUser, ProblemDetail, TaskResponse, TaskStatus, TaskWriteRequest, UserProfile } from '../../core/api.models';
import { AuthService } from '../../core/auth.service';
import { TaskApiService } from '../../core/task-api.service';
import { canAssignTask as canAssignTaskForUser, canChangeTaskStatus, canDeleteTask as canDeleteTaskForUser,
  canEditTask as canEditTaskForUser, canManageTask as canManageTaskForUser, nextTaskStatus } from '../../core/task-permissions';
import { UserApiService } from '../../core/user-api.service';
import { PriorityIndicator } from '../../shared/priority-indicator/priority-indicator';
import { StatusBadge } from '../../shared/status-badge/status-badge';
import { TaskEditor } from '../../shared/task-editor/task-editor';


@Component({
  selector: 'app-task-detail-page',
  imports: [DatePipe, PriorityIndicator, ReactiveFormsModule, RouterLink, StatusBadge, TaskEditor],
  templateUrl: './task-detail-page.html',
  styleUrl: './task-detail-page.scss',
})
export class TaskDetailPage {
  private readonly auth = inject(AuthService);
  private readonly taskApi = inject(TaskApiService);
  private readonly userApi = inject(UserApiService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly taskId = signal('');
  readonly editRequested = signal(false);
  readonly task = signal<TaskResponse | null>(null);
  readonly profile = signal<UserProfile | null>(null);
  readonly isLoading = signal(true);
  readonly isSaving = signal(false);
  readonly isDeleting = signal(false);
  readonly isEditing = signal(false);
  readonly showDeleteDialog = signal(false);
  readonly errorMessage = signal('');
  readonly actionError = signal('');
  readonly successMessage = signal('');
  readonly invalidFields = signal<string[]>([]);
  readonly assigneeId = new FormControl('', { nonNullable: true });
  readonly employees = signal<AssignableUser[]>([]);
  readonly employeePage = signal(0);
  readonly employeeTotalPages = signal(0);
  readonly employeesLoading = signal(false);
  readonly employeesError = signal('');
  readonly isAdmin = computed(() => this.profile()?.role === 'ADMIN');
  readonly canAssignTask = computed(() => {
    const task = this.task();
    return !!task && canAssignTaskForUser(task, this.profile());
  });
  readonly canDeleteTask = computed(() => {
    const task = this.task();
    return !!task && canDeleteTaskForUser(task, this.profile());
  });
  readonly canManageTask = computed(() => {
    const task = this.task();
    return !!task && canManageTaskForUser(task, this.profile());
  });
  readonly canEditTask = computed(() => {
    const task = this.task();
    return !!task && canEditTaskForUser(task, this.profile());
  });
  readonly canChangeStatus = computed(() => {
    const task = this.task();
    return !!task && canChangeTaskStatus(task, this.profile());
  });

  constructor() {
    this.auth.currentUser().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (profile) => {
        this.profile.set(profile);
        this.enableRequestedEdit();
        if (this.canAssignTask() && this.task()?.status === 'PENDING') this.loadEmployees(0);
      },
    });
    this.route.paramMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      const id = params.get('id');
      if (!id) {
        this.errorMessage.set('A task ID is required.');
        this.isLoading.set(false);
        return;
      }
      this.taskId.set(id);
      this.loadTask();
    });
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      this.editRequested.set(params.get('edit') === 'true');
      this.enableRequestedEdit();
    });
  }

  loadTask(): void {
    const id = this.taskId();
    if (!id) return;
    this.isLoading.set(true);
    this.errorMessage.set('');
    this.actionError.set('');
    this.successMessage.set('');
    this.taskApi.getTask(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (task) => {
        this.task.set(task);
        this.enableRequestedEdit();
        if (this.canAssignTask() && task.status === 'PENDING') this.loadEmployees(0);
        this.isLoading.set(false);
      },
      error: (error: unknown) => {
        this.isLoading.set(false);
        this.errorMessage.set(this.describeLoadError(error));
      },
    });
  }

  saveDetails(request: TaskWriteRequest): void {
    const task = this.task();
    if (!task || !this.canEditTask() || this.isSaving() || this.isDeleting()) return;
    this.isSaving.set(true);
    this.clearActionFeedback();
    this.taskApi.updateTask(task.id, task.version, request).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (response) => {
        this.isSaving.set(false);
        if (!response.body) {
          this.actionError.set('The API did not return the updated task. Reload to confirm the saved version.');
          return;
        }
        this.task.set(response.body);
        this.setEditing(false);
        this.successMessage.set('Task details updated.');
      },
      error: (error: unknown) => {
        this.isSaving.set(false);
        this.setActionError(error);
      },
    });
  }

  assignExistingUser(): void {
    if (!this.canSubmitAssignment) return;
    this.assign(this.assigneeId.value);
  }

  assignToSelf(): void {
    const profile = this.profile();
    if (profile && this.canAssignTask() && this.task()?.assignedTo !== profile.id) this.assign(profile.id);
  }

  unassign(): void {
    if (!this.task()?.assignedTo) return;
    this.assign(null);
  }

  changeStatus(status: TaskStatus): void {
    const task = this.task();
    if (!task || !this.canChangeStatus() || this.nextStatus(task) !== status || this.isSaving() || this.isDeleting()) return;
    this.isSaving.set(true);
    this.clearActionFeedback();
    this.taskApi.changeStatus(task.id, task.version, status).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (response) => {
        this.isSaving.set(false);
        if (!response.body) {
          this.actionError.set('The API did not return the updated task. Reload to confirm the saved version.');
          return;
        }
        this.task.set(response.body);
        this.successMessage.set('Task status updated.');
      },
      error: (error: unknown) => {
        this.isSaving.set(false);
        this.setActionError(error);
      },
    });
  }

  nextStatus(task: TaskResponse): TaskStatus | null {
    return nextTaskStatus(task, this.profile());
  }

  confirmDelete(): void {
    const task = this.task();
    if (!task || !this.canDeleteTask() || this.isDeleting() || this.isSaving()) return;
    this.isDeleting.set(true);
    this.actionError.set('');
    this.taskApi.deleteTask(task.id, task.version).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.isDeleting.set(false);
        void this.router.navigate(['/app/tasks'], { queryParams: { deletedTask: task.id } });
      },
      error: (error: unknown) => {
        this.isDeleting.set(false);
        this.showDeleteDialog.set(false);
        this.setActionError(error);
      },
    });
  }

  creatorLabel(task: TaskResponse): string {
    return task.createdBy === this.profile()?.id
      ? this.profile()?.username ?? task.createdByUsername
      : task.createdByUsername;
  }

  assigneeLabel(task: TaskResponse): string {
    if (!task.assignedTo) return 'Unassigned';
    if (task.assignedTo === this.profile()?.id) return this.profile()?.username ?? task.assignedToUsername ?? 'You';
    return task.assignedToUsername ?? 'Assigned';
  }

  loadEmployees(page = this.employeePage()): void {
    this.employeesLoading.set(true);
    this.employeesError.set('');
    this.employees.set([]);
    this.userApi.listAssignableUsers(page, 100).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (result) => {
        this.employees.set(result.content);
        this.employeePage.set(result.number);
        this.employeeTotalPages.set(result.totalPages);
        this.employeesLoading.set(false);
      },
      error: (error: unknown) => {
        this.employeesLoading.set(false);
        this.employeesError.set(error instanceof HttpErrorResponse && error.status === 0
          ? 'Available employees could not be loaded. Check the API connection and try again.'
          : error instanceof HttpErrorResponse && error.status === 403
            ? 'Your account cannot load assignment choices.'
            : 'Available employees could not be loaded.');
      },
    });
  }

  changeEmployeePage(direction: -1 | 1): void {
    const next = this.employeePage() + direction;
    if (next < 0 || next >= this.employeeTotalPages()) return;
    this.assigneeId.setValue('');
    this.loadEmployees(next);
  }

  get canSubmitAssignment(): boolean {
    const task = this.task();
    const selectedId = this.assigneeId.value;
    return !!selectedId && selectedId !== task?.assignedTo && !this.isSaving();
  }

  setEditing(value: boolean): void {
    if (value && !this.canEditTask()) return;
    this.isEditing.set(value);
    this.clearActionFeedback();
    if (!value && this.editRequested()) {
      this.editRequested.set(false);
      void this.router.navigate([], { relativeTo: this.route, queryParams: { edit: null }, queryParamsHandling: 'merge', replaceUrl: true });
    }
  }

  private enableRequestedEdit(): void {
    const task = this.task();
    if (!this.editRequested() || !this.canManageTask()) return;
    if (task?.status === 'COMPLETED') {
      this.isEditing.set(false);
      this.actionError.set('Completed tasks are read-only.');
      void this.router.navigate([], { relativeTo: this.route, queryParams: { edit: null }, queryParamsHandling: 'merge', replaceUrl: true });
      this.editRequested.set(false);
      return;
    }
    this.isEditing.set(true);
  }

  private assign(assigneeId: string | null): void {
    const task = this.task();
    if (!task || !this.canAssignTask() || task.status !== 'PENDING' || this.isSaving() || this.isDeleting()) return;
    this.isSaving.set(true);
    this.clearActionFeedback();
    this.taskApi.assignTask(task.id, task.version, assigneeId).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (response) => {
        this.isSaving.set(false);
        if (!response.body) {
          this.actionError.set('The API did not return the updated task. Reload to confirm the saved version.');
          return;
        }
        this.task.set(response.body);
        this.assigneeId.setValue('');
        this.successMessage.set(assigneeId ? 'Task assignment updated.' : 'Task unassigned.');
      },
      error: (error: unknown) => {
        this.isSaving.set(false);
        this.setActionError(error);
      },
    });
  }

  private clearActionFeedback(): void {
    this.actionError.set('');
    this.successMessage.set('');
    this.invalidFields.set([]);
  }

  private describeLoadError(error: unknown): string {
    if (!(error instanceof HttpErrorResponse)) return 'Task details could not be loaded.';
    if (error.status === 404) return 'This task is unavailable or you do not have access to it.';
    if (error.status === 0) return 'The task service could not be reached. Check the API connection and try again.';
    return 'Task details could not be loaded. Please try again.';
  }

  private setActionError(error: unknown): void {
    if (!(error instanceof HttpErrorResponse)) {
      this.actionError.set('The task action could not be completed. Please try again.');
      return;
    }
    if (error.status === 0) {
      this.actionError.set('The task service could not be reached. Check the API connection and try again.');
    } else if (error.status === 409) {
      const code = (error.error as ProblemDetail | null)?.code;
      if (code === 'TASK_COMPLETED_READ_ONLY') {
        this.isEditing.set(false);
        this.showDeleteDialog.set(false);
        this.loadTask();
        this.actionError.set('This task has been completed and is now read-only.');
      } else if (code === 'TASK_ASSIGNEE_REQUIRED') {
        this.actionError.set('Assign this task to an employee before starting it.');
      } else {
        this.actionError.set('This task changed after you opened it. Reload the latest version before trying again.');
      }
    } else if (error.status === 404) {
      this.actionError.set('The task or selected user is no longer available, or your access has changed.');
    } else if (error.status === 403) {
      this.actionError.set('Your current account permissions do not allow this action.');
    } else if (error.status === 400) {
      const problem = error.error as ProblemDetail | null;
      this.invalidFields.set(problem?.invalidFields ?? []);
      this.actionError.set('The API rejected the submitted values. Review the details and try again.');
    } else if (error.status === 428) {
      this.actionError.set('The task version is missing. Reload the task and try again.');
    } else {
      this.actionError.set('The task action could not be completed. Please try again.');
    }
  }
}
