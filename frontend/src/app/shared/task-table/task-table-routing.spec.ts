import { Component } from '@angular/core';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router, RouterOutlet } from '@angular/router';
import { of } from 'rxjs';
import { TaskResponse } from '../../core/api.models';
import { AuthService } from '../../core/auth.service';
import { TaskApiService } from '../../core/task-api.service';
import { UserApiService } from '../../core/user-api.service';
import { TaskDetailPage } from '../../pages/tasks/task-detail-page';
import { TaskTable } from './task-table';

const task: TaskResponse = {
  id: 'task-route-id',
  title: 'Review service readiness',
  description: null,
  status: 'PENDING',
  priority: 'MEDIUM',
  createdBy: 'creator-id',
  createdByUsername: 'creator',
  assignedTo: null,
  assignedToUsername: null,
  dueDate: null,
  createdAt: '2026-01-01T00:00:00Z',
  updatedAt: '2026-01-01T00:00:00Z',
  version: 0,
};

@Component({
  standalone: true,
  imports: [RouterOutlet, TaskTable],
  template: `<app-task-table [tasks]="tasks" [profile]="profile" /><router-outlet />`,
})
class TaskTableRouteHost {
  readonly tasks = [task];
  readonly profile = { id: 'creator-id', username: 'creator', role: 'USER' as const, passwordChangeRequired: false as const };
}

describe('Task table details routing', () => {
  let fixture: ComponentFixture<TaskTableRouteHost>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TaskTableRouteHost, TaskDetailPage],
      providers: [
        provideRouter([{ path: 'app/tasks/:id', component: TaskDetailPage }]),
        { provide: AuthService, useValue: { currentUser: () => of({ id: 'creator-id', username: 'creator', role: 'USER', passwordChangeRequired: false }) } },
        { provide: TaskApiService, useValue: { getTask: () => of(task), revision: () => 0 } },
        { provide: UserApiService, useValue: { listAssignableUsers: () => of({
          content: [], totalElements: 0, totalPages: 0, number: 0, size: 100, first: true, last: true,
        }) } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(TaskTableRouteHost);
    fixture.detectChanges();
  });

  it('opens the task detail route in normal viewing mode from Details', async () => {
    (fixture.nativeElement.querySelector('.details-action') as HTMLAnchorElement).click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(TestBed.inject(Router).url).toBe('/app/tasks/task-route-id');
    expect(fixture.nativeElement.querySelector('app-task-detail-page')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('#detail-title')?.textContent).toContain(task.title);
    expect(fixture.nativeElement.querySelector('app-task-editor')).toBeNull();
  });
});
