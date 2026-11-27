import { DatePipe } from '@angular/common';
import { Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';
import { TaskResponse, UserProfile } from '../../core/api.models';
import { canDeleteTask } from '../../core/task-permissions';
import { PriorityIndicator } from '../priority-indicator/priority-indicator';
import { StatusBadge } from '../status-badge/status-badge';

@Component({
  selector: 'app-task-table',
  imports: [DatePipe, PriorityIndicator, RouterLink, StatusBadge],
  templateUrl: './task-table.html',
  styleUrl: './task-table.scss',
})
export class TaskTable {
  readonly tasks = input.required<TaskResponse[]>();
  readonly profile = input<UserProfile | null>(null);
  readonly emptyTitle = input('No tasks found');
  readonly emptyDescription = input('Try adjusting your filters or search terms.');
  readonly deleteRequested = output<TaskResponse>();

  assigneeLabel(task: TaskResponse): string {
    if (!task.assignedTo) return 'Unassigned';
    if (task.assignedTo === this.profile()?.id) return this.profile()?.username ?? task.assignedToUsername ?? 'You';
    return task.assignedToUsername ?? 'Assigned';
  }

  canDelete(task: TaskResponse): boolean {
    return canDeleteTask(task, this.profile());
  }

  isOverdue(task: TaskResponse): boolean {
    if (!task.dueDate || task.status === 'COMPLETED') return false;
    return new Date(task.dueDate).getTime() < Date.now();
  }

}
