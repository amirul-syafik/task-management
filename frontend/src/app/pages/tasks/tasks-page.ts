import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { TaskApiService } from '../../core/task-api.service';
import { ProblemDetail, TaskPage, TaskPriority, TaskResponse, TaskStatus, UserProfile } from '../../core/api.models';
import { AuthService } from '../../core/auth.service';
import { TaskTable } from '../../shared/task-table/task-table';

@Component({
  selector: 'app-tasks-page',
  imports: [ReactiveFormsModule, RouterLink, TaskTable],
  templateUrl: './tasks-page.html',
  styleUrl: './tasks-page.scss',
})
export class TasksPage {
  private readonly taskApi = inject(TaskApiService);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly destroyRef = inject(DestroyRef);

  readonly page = signal<TaskPage | null>(null);
  readonly createdTaskId = signal('');
  readonly deletedTaskId = signal('');
  readonly deleteSuccessMessage = signal('');
  readonly taskPendingDeletion = signal<TaskResponse | null>(null);
  readonly deleteError = signal('');
  readonly isDeleting = signal(false);
  readonly profile = signal<UserProfile | null>(null);
  readonly isLoading = signal(false);
  readonly errorMessage = signal('');
  readonly pageIndex = signal(0);
  readonly statusFilter = signal<TaskStatus | ''>('');
  readonly priorityFilter = signal<TaskPriority | ''>('');
  readonly searchQuery = signal('');
  readonly searchControl = new FormControl('', { nonNullable: true });
  readonly pageSize = 20;
  readonly sortControl = new FormControl('createdAt,desc', { nonNullable: true });
  readonly filteredTasks = computed(() => {
    const content = this.page()?.content ?? [];
    const query = this.searchQuery().trim().toLocaleLowerCase();
    if (!query) return content;
    return content.filter((task) => `${task.id} ${task.title} ${task.description ?? ''}`.toLocaleLowerCase().includes(query));
  });

  constructor() {
    this.auth.currentUser().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (profile) => this.profile.set(profile) });
    this.route.queryParamMap.pipe(takeUntilDestroyed(this.destroyRef)).subscribe((params) => {
      this.createdTaskId.set(params.get('createdTask') ?? '');
      this.deletedTaskId.set(params.get('deletedTask') ?? '');
    });
    let observedRevision = this.taskApi.revision();
    effect(() => {
      const revision = this.taskApi.revision();
      if (revision !== observedRevision) {
        observedRevision = revision;
        untracked(() => {
          this.pageIndex.set(0);
          this.loadTasks();
        });
      }
    });
    this.loadTasks();
  }

  loadTasks(): void {
    this.isLoading.set(true);
    this.errorMessage.set('');
    this.taskApi.listTasks({
      page: this.pageIndex(),
      size: this.pageSize,
      sort: this.sortControl.value,
      status: this.statusFilter() || undefined,
      priority: this.priorityFilter() || undefined,
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (page) => {
        this.page.set(page);
        const pending = this.taskPendingDeletion();
        const refreshedPending = pending && page.content.find((task) => task.id === pending.id);
        if (refreshedPending) this.taskPendingDeletion.set(refreshedPending);
        this.isLoading.set(false);
      },
      error: (error: unknown) => {
        this.errorMessage.set(this.describeError(error));
        this.isLoading.set(false);
      },
    });
  }

  applyFilters(): void {
    this.statusFilter.set(this.statusControlValue());
    this.priorityFilter.set(this.priorityControlValue());
    this.pageIndex.set(0);
    this.loadTasks();
  }

  clearFilters(): void {
    this.searchControl.setValue('');
    this.statusControl.setValue('');
    this.priorityControl.setValue('');
    this.sortControl.setValue('createdAt,desc');
    this.searchQuery.set('');
    this.statusFilter.set('');
    this.priorityFilter.set('');
    this.pageIndex.set(0);
    this.loadTasks();
  }

  previousPage(): void {
    if (this.pageIndex() === 0) return;
    this.pageIndex.update((value) => value - 1);
    this.loadTasks();
  }

  nextPage(): void {
    const current = this.page();
    if (!current || current.last) return;
    this.pageIndex.update((value) => value + 1);
    this.loadTasks();
  }

  updateSearch(): void {
    this.searchQuery.set(this.searchControl.value);
  }

  requestDelete(task: TaskResponse): void {
    this.deleteError.set('');
    this.deleteSuccessMessage.set('');
    this.taskPendingDeletion.set(task);
  }

  cancelDelete(): void {
    if (this.isDeleting()) return;
    this.taskPendingDeletion.set(null);
    this.deleteError.set('');
  }

  confirmDelete(): void {
    const task = this.taskPendingDeletion();
    if (!task || this.isDeleting()) return;
    this.isDeleting.set(true);
    this.deleteError.set('');
    this.taskApi.deleteTask(task.id, task.version).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.isDeleting.set(false);
        this.taskPendingDeletion.set(null);
        this.deleteSuccessMessage.set('Task deleted successfully.');
      },
      error: (error: unknown) => {
        this.isDeleting.set(false);
        const problem = error instanceof HttpErrorResponse ? error.error as ProblemDetail | null : null;
        this.deleteError.set(error instanceof HttpErrorResponse && error.status === 409
          ? problem?.code === 'TASK_COMPLETED_READ_ONLY'
            ? 'Completed tasks cannot be deleted. Refresh the task list to see the current status.'
            : 'This task changed after the list was loaded. Refresh the task list before deleting it.'
          : error instanceof HttpErrorResponse && error.status === 404
            ? 'This task is no longer available or your access has changed.'
            : error instanceof HttpErrorResponse && error.status === 403
              ? 'Your current permissions do not allow deleting this task.'
              : 'The task could not be deleted. Please try again.');
      },
    });
  }

  get firstRow(): number {
    const count = this.page()?.content.length ?? 0;
    return count === 0 ? 0 : this.pageIndex() * this.pageSize + 1;
  }

  get lastRow(): number {
    const page = this.page();
    return page ? this.pageIndex() * this.pageSize + page.content.length : 0;
  }

  private statusControlValue(): TaskStatus | '' {
    return this.statusControl.value as TaskStatus | '';
  }

  private priorityControlValue(): TaskPriority | '' {
    return this.priorityControl.value as TaskPriority | '';
  }

  private describeError(error: unknown): string {
    if (error instanceof HttpErrorResponse && error.status === 0) {
      return 'The task service could not be reached. Check the API connection and try again.';
    }
    return 'Tasks could not be loaded. Please try again.';
  }

  readonly statusControl = new FormControl<TaskStatus | ''>('', { nonNullable: true });
  readonly priorityControl = new FormControl<TaskPriority | ''>('', { nonNullable: true });
}
