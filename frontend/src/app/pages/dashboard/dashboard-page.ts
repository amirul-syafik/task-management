import { DatePipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { forkJoin } from 'rxjs';
import { AuthService } from '../../core/auth.service';
import { TaskApiService } from '../../core/task-api.service';
import { TaskResponse, UserProfile } from '../../core/api.models';
import { PriorityIndicator } from '../../shared/priority-indicator/priority-indicator';
import { StatusBadge } from '../../shared/status-badge/status-badge';

@Component({
  selector: 'app-dashboard-page',
  imports: [DatePipe, RouterLink, PriorityIndicator, StatusBadge],
  templateUrl: './dashboard-page.html',
  styleUrl: './dashboard-page.scss',
})
export class DashboardPage {
  private readonly auth = inject(AuthService);
  private readonly taskApi = inject(TaskApiService);
  private readonly destroyRef = inject(DestroyRef);

  readonly profile = signal<UserProfile | null>(null);
  readonly isLoading = signal(true);
  readonly errorMessage = signal('');
  readonly total = signal(0);
  readonly pending = signal(0);
  readonly inProgress = signal(0);
  readonly completed = signal(0);
  readonly recentTasks = signal<TaskResponse[]>([]);
  readonly attentionTasks = signal<TaskResponse[]>([]);
  readonly greeting = computed(() => {
    const hour = new Date().getHours();
    return hour < 12 ? 'Good morning' : hour < 18 ? 'Good afternoon' : 'Good evening';
  });
  readonly displayName = computed(() => this.profile()?.username ?? 'your workspace');
  readonly todayLabel = new Intl.DateTimeFormat(undefined, { weekday: 'long', month: 'long', day: 'numeric' }).format(new Date());

  constructor() {
    this.auth.currentUser().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: (profile) => this.profile.set(profile) });
    let observedRevision = this.taskApi.revision();
    effect(() => {
      const revision = this.taskApi.revision();
      if (revision !== observedRevision) {
        observedRevision = revision;
        untracked(() => this.loadDashboard());
      }
    });
    this.loadDashboard();
  }

  loadDashboard(): void {
    this.isLoading.set(true);
    this.errorMessage.set('');
    const now = new Date();
    const threeDaysFromNow = new Date(now.getTime() + 3 * 24 * 60 * 60 * 1000);
    const nowIso = now.toISOString();
    const threeDaysIso = threeDaysFromNow.toISOString();

    forkJoin({
      all: this.taskApi.listTasks({ page: 0, size: 1 }),
      pending: this.taskApi.listTasks({ page: 0, size: 1, status: 'PENDING' }),
      inProgress: this.taskApi.listTasks({ page: 0, size: 1, status: 'IN_PROGRESS' }),
      completed: this.taskApi.listTasks({ page: 0, size: 1, status: 'COMPLETED' }),
      recent: this.taskApi.listTasks({ page: 0, size: 5, sort: 'updatedAt,desc' }),
      overduePending: this.taskApi.listTasks({ page: 0, size: 5, sort: 'dueDate,asc', status: 'PENDING', dueDateTo: nowIso }),
      overdueInProgress: this.taskApi.listTasks({ page: 0, size: 5, sort: 'dueDate,asc', status: 'IN_PROGRESS', dueDateTo: nowIso }),
      upcomingPending: this.taskApi.listTasks({ page: 0, size: 5, sort: 'dueDate,asc', status: 'PENDING', dueDateFrom: nowIso, dueDateTo: threeDaysIso }),
      upcomingInProgress: this.taskApi.listTasks({ page: 0, size: 5, sort: 'dueDate,asc', status: 'IN_PROGRESS', dueDateFrom: nowIso, dueDateTo: threeDaysIso }),
    }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (data) => {
        this.total.set(data.all.totalElements);
        this.pending.set(data.pending.totalElements);
        this.inProgress.set(data.inProgress.totalElements);
        this.completed.set(data.completed.totalElements);
        this.recentTasks.set(data.recent.content);
        const unique = new Map<string, TaskResponse>();
        [...data.overduePending.content, ...data.overdueInProgress.content,
          ...data.upcomingPending.content, ...data.upcomingInProgress.content]
          .filter((task) => task.dueDate !== null)
          .forEach((task) => unique.set(task.id, task));
        this.attentionTasks.set([...unique.values()].sort((a, b) => (a.dueDate ?? '').localeCompare(b.dueDate ?? '')).slice(0, 5));
        this.isLoading.set(false);
      },
      error: (error: unknown) => {
        this.errorMessage.set(error instanceof HttpErrorResponse && error.status === 0
          ? 'The task service could not be reached. Check the API connection and try again.'
          : 'Workspace activity could not be loaded. Please try again.');
        this.isLoading.set(false);
      },
    });
  }

  isOverdue(task: TaskResponse): boolean {
    if (!task.dueDate || task.status === 'COMPLETED') return false;
    return new Date(task.dueDate).getTime() < Date.now();
  }
}
