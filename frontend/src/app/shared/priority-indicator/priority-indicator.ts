import { Component, input } from '@angular/core';
import { TitleCasePipe } from '@angular/common';
import { TaskPriority } from '../../core/api.models';

@Component({
  selector: 'app-priority-indicator',
  template: `
    <span class="priority" [class.low]="priority() === 'LOW'"
      [class.medium]="priority() === 'MEDIUM'" [class.high]="priority() === 'HIGH'">
      <span class="priority-mark" aria-hidden="true"></span>
      {{ priority() | titlecase }}
    </span>
  `,
  styleUrl: './priority-indicator.scss',
  imports: [TitleCasePipe],
})
export class PriorityIndicator {
  readonly priority = input.required<TaskPriority>();
}
