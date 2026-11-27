import { Component, input } from '@angular/core';
import { TaskStatus } from '../../core/api.models';

@Component({
  selector: 'app-status-badge',
  template: `
    <span class="status-badge" [class.pending]="status() === 'PENDING'"
      [class.in-progress]="status() === 'IN_PROGRESS'" [class.completed]="status() === 'COMPLETED'">
      <span class="status-dot" aria-hidden="true"></span>
      {{ label() }}
    </span>
  `,
  styleUrl: './status-badge.scss',
})
export class StatusBadge {
  readonly status = input.required<TaskStatus>();
  readonly label = () => this.status().replace('_', ' ');
}
