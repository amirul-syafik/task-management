import { ComponentFixture, TestBed } from '@angular/core/testing';
import { HttpErrorResponse, HttpResponse } from '@angular/common/http';
import { ActivatedRoute, Router, convertToParamMap, provideRouter } from '@angular/router';
import { Subject, of, throwError } from 'rxjs';
import { TaskResponse, UserProfile } from '../../core/api.models';
import { AuthService } from '../../core/auth.service';
import { TaskApiService } from '../../core/task-api.service';
import { UserApiService } from '../../core/user-api.service';
import { TaskDetailPage } from './task-detail-page';

const TASK_ID = 'ae6ae5a7-17d6-4e5f-bc76-dbc21e9dd1ae';
const CREATOR_ID = 'c2c1b9e8-74ce-4204-a39d-f30be7a93c4b';
const ASSIGNEE_ID = 'f8f34543-6330-453b-9e48-47567f0e9110';

const task: TaskResponse = {
  id: TASK_ID,
  title: 'Write integration notes',
  description: null,
  status: 'PENDING',
  priority: 'MEDIUM',
  createdBy: CREATOR_ID,
  createdByUsername: 'creator',
  assignedTo: ASSIGNEE_ID,
  assignedToUsername: 'assignee',
  dueDate: null,
  createdAt: '2031-04-05T09:30:00Z',
  updatedAt: '2031-04-05T09:30:00Z',
  version: 2,
};

describe('TaskDetailPage authorization affordances and status transitions', () => {
  let fixture: ComponentFixture<TaskDetailPage>;
  let page: TaskDetailPage;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [TaskDetailPage],
      providers: [
        provideRouter([]),
        { provide: ActivatedRoute, useValue: { paramMap: of(convertToParamMap({ id: TASK_ID })), queryParamMap: of(convertToParamMap({})) } },
        { provide: AuthService, useValue: { currentUser: () => of({ id: 'another-user', username: 'member', role: 'USER', passwordChangeRequired: false }) } },
        { provide: TaskApiService, useValue: {
          getTask: () => of(task), revision: () => 0,
          assignTask: () => of(new HttpResponse({ body: task })),
          changeStatus: () => of(new HttpResponse({ body: task })),
          deleteTask: () => of(new HttpResponse<void>({ status: 204 })),
        } },
        { provide: UserApiService, useValue: { listAssignableUsers: () => of({
          content: [{ id: ASSIGNEE_ID, username: 'assignee' }],
          totalElements: 1, totalPages: 1, number: 0, size: 100, first: true, last: true,
        }) } },
      ],
    }).compileComponents();
    fixture = TestBed.createComponent(TaskDetailPage);
    page = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('hides mutation controls from an unrelated user while retaining safe task details', () => {
    expect(page.canManageTask()).toBe(false);
    const html = fixture.nativeElement as HTMLElement;
    expect(html.querySelector('.heading-actions')).toBeNull();
    expect(html.querySelector('.assignment-panel')).toBeNull();
    expect(html.textContent).toContain('assignee');
  });

  it('allows task creators and assignees to manage their task', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    expect(page.canManageTask()).toBe(true);

    page.profile.set({ id: ASSIGNEE_ID, username: 'assignee', role: 'USER', passwordChangeRequired: false });
    expect(page.canManageTask()).toBe(true);
    expect(page.canDeleteTask()).toBe(false);
  });

  it('allows only creators and admins to delete and assign tasks', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    expect(page.canDeleteTask()).toBe(true);
    expect(page.canAssignTask()).toBe(true);
    page.profile.set({ id: 'another-user', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    expect(page.canDeleteTask()).toBe(true);
    expect(page.canAssignTask()).toBe(true);
  });

  it('allows admins to manage any task', () => {
    page.profile.set({ id: 'another-user', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    expect(page.canManageTask()).toBe(true);
    expect(page.isAdmin()).toBe(true);
  });

  it('shows exactly one authorized Edit details action and opens edit mode from the header', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    fixture.detectChanges();
    const html = fixture.nativeElement as HTMLElement;
    const editButtons = [...html.querySelectorAll('button')].filter((button) => button.textContent?.trim() === 'Edit details');
    expect(editButtons).toHaveLength(1);
    expect(html.querySelector('.description-panel .text-action')).toBeNull();

    editButtons[0].click();
    fixture.detectChanges();
    expect(page.isEditing()).toBe(true);
    expect(html.querySelector('app-task-editor')).not.toBeNull();
  });

  it('shows primary status actions only for authorized users and valid transitions', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    fixture.detectChanges();
    const html = fixture.nativeElement as HTMLElement;
    expect(html.querySelector('.primary-status-action')).toBeNull();

    page.profile.set({ id: ASSIGNEE_ID, username: 'assignee', role: 'USER', passwordChangeRequired: false });
    fixture.detectChanges();
    expect(html.querySelector('.primary-status-action')?.textContent).toContain('Start task');

    page.task.set({ ...task, status: 'IN_PROGRESS' });
    fixture.detectChanges();
    expect(html.querySelector('.primary-status-action')?.textContent).toContain('Complete task');

    page.task.set({ ...task, status: 'COMPLETED' });
    fixture.detectChanges();
    expect(html.querySelector('.primary-status-action')).toBeNull();

    page.profile.set({ id: 'unrelated', username: 'unrelated', role: 'USER', passwordChangeRequired: false });
    page.task.set({ ...task, status: 'PENDING' });
    fixture.detectChanges();
    expect(html.querySelector('.primary-status-action')).toBeNull();
  });

  it('does not display version numbers or raw task and user UUIDs', () => {
    page.profile.set({ id: 'unrelated', username: 'visitor', role: 'USER', passwordChangeRequired: false });
    fixture.detectChanges();
    const text = (fixture.nativeElement as HTMLElement).textContent ?? '';
    expect(text).not.toContain('Version 2');
    expect(text).not.toContain(TASK_ID);
    expect(text).not.toContain(CREATOR_ID);
    expect(text).not.toContain(ASSIGNEE_ID);
  });

  it('exposes only the backend-supported forward status transitions', () => {
    page.profile.set({ id: 'admin-user', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    expect(page.nextStatus({ ...task, status: 'PENDING' })).toBe('IN_PROGRESS');
    expect(page.nextStatus({ ...task, status: 'IN_PROGRESS' })).toBe('COMPLETED');
    expect(page.nextStatus({ ...task, status: 'COMPLETED' })).toBeNull();
  });

  it('does not offer lifecycle mutations for completed tasks to any role', () => {
    page.task.set({ ...task, status: 'COMPLETED' });
    for (const profile of [
      { id: CREATOR_ID, username: 'creator', role: 'USER' as const, passwordChangeRequired: false as const },
      { id: ASSIGNEE_ID, username: 'assignee', role: 'USER' as const, passwordChangeRequired: false as const },
      { id: 'admin', username: 'admin', role: 'ADMIN' as const, passwordChangeRequired: false as const },
    ]) {
      page.profile.set(profile);
      fixture.detectChanges();
      const html = fixture.nativeElement as HTMLElement;
      expect(page.canEditTask()).toBe(false);
      expect(page.canDeleteTask()).toBe(false);
      expect(html.querySelector('.primary-status-action')).toBeNull();
      expect(html.querySelector('.secondary-action')).toBeNull();
      expect(html.querySelector('.danger-action')).toBeNull();
      expect(html.textContent).toContain('completed and read-only');
    }
  });

  it('requires an assignee before a task can be started, including by ADMIN', () => {
    page.profile.set({ id: 'admin', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    expect(page.nextStatus({ ...task, status: 'PENDING', assignedTo: null })).toBeNull();
    expect(page.nextStatus({ ...task, status: 'PENDING', assignedTo: ASSIGNEE_ID })).toBe('IN_PROGRESS');
  });

  it('does not enter edit mode for a completed task even when edit=true is requested directly', () => {
    const completedTask = { ...task, status: 'COMPLETED' as const };
    vi.spyOn(TestBed.inject(TaskApiService), 'getTask').mockReturnValue(of(completedTask));
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    page.editRequested.set(true);

    page.loadTask();
    fixture.detectChanges();

    expect(page.isEditing()).toBe(false);
    expect(page.actionError()).toContain('read-only');
    expect((fixture.nativeElement as HTMLElement).querySelector('app-task-editor')).toBeNull();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('completed and read-only');
  });

  it('shows directory usernames instead of UUID assignment choices', () => {
    page.profile.set({ id: 'another-user', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    page.loadEmployees();
    fixture.detectChanges();
    const html = fixture.nativeElement as HTMLElement;
    expect(html.textContent).toContain('assignee');
    expect(html.textContent).not.toContain(ASSIGNEE_ID);
    expect(html.textContent).not.toContain(CREATOR_ID);
  });

  it('offers assignment controls while pending and hides them after work starts or completes', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    page.task.set({ ...task, status: 'PENDING', assignedTo: null, assignedToUsername: null });
    page.loadEmployees(0);
    fixture.detectChanges();
    let html = fixture.nativeElement as HTMLElement;
    expect(html.querySelector('#assignee-id')).not.toBeNull();
    expect(html.querySelector('#assignee-id')?.textContent).toContain('assignee');
    expect(html.textContent).toContain('Assign to me');
    expect(html.querySelector('.secondary-small')).toBeNull();
    expect(html.querySelector('.directory-page-controls')).toBeNull();

    page.task.set({ ...task, status: 'IN_PROGRESS' });
    fixture.detectChanges();
    html = fixture.nativeElement as HTMLElement;
    expect(html.textContent).toContain('Assignment is locked because work has started.');
    expect(html.querySelector('.assignment-form')).toBeNull();
    expect(html.querySelector('.self-assignment')).toBeNull();

    page.task.set({ ...task, status: 'COMPLETED' });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Assignment is locked because this task is completed.');
    page.profile.set({ id: 'another-user', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Assignment is locked because this task is completed.');
    expect((fixture.nativeElement as HTMLElement).querySelector('.assignment-controls')).toBeNull();
  });

  it('uses the authenticated assignable-user response and keeps other employees selectable', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    page.task.set({ ...task, createdBy: CREATOR_ID, assignedTo: null, assignedToUsername: null });
    const list = vi.spyOn(TestBed.inject(UserApiService), 'listAssignableUsers');

    page.loadEmployees(0);

    expect(list).toHaveBeenCalledWith(0, 100);
    fixture.detectChanges();
    const select = (fixture.nativeElement as HTMLElement).querySelector<HTMLSelectElement>('#assignee-id')!;
    expect([...select.options].map((option) => option.value)).not.toContain(CREATOR_ID);
    expect([...select.options].map((option) => option.textContent)).toContain('assignee');
  });

  it('keeps the self-assignment shortcut and hides it when already assigned to self', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    page.task.set({ ...task, createdBy: CREATOR_ID, assignedTo: null, assignedToUsername: null });
    page.loadEmployees(0);
    const assignTask = vi.spyOn(TestBed.inject(TaskApiService), 'assignTask')
      .mockReturnValue(of(new HttpResponse({ body: { ...task, assignedTo: CREATOR_ID, version: 3 } })));
    fixture.detectChanges();
    const html = fixture.nativeElement as HTMLElement;
    html.querySelector<HTMLButtonElement>('.self-assignment')!.click();
    expect(assignTask).toHaveBeenCalledWith(TASK_ID, 2, CREATOR_ID);
    expect(page.task()?.assignedTo).toBe(CREATOR_ID);
    fixture.detectChanges();
    expect(html.querySelector('.self-assignment')).toBeNull();
    expect(html.querySelector('.assignment-controls .secondary-small')?.textContent).toContain('Unassign');
  });

  it('shows reassignment and unassign only when assigned, and disables the existing assignee choice', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    page.task.set({ ...task, createdBy: CREATOR_ID, assignedTo: null, assignedToUsername: null });
    page.loadEmployees(0);
    fixture.detectChanges();
    let html = fixture.nativeElement as HTMLElement;
    expect(html.querySelector('.secondary-small')).toBeNull();
    expect(html.querySelector('.assignment-form .primary-small')?.textContent).toContain('Assign');

    page.task.set({ ...task, createdBy: CREATOR_ID, assignedTo: ASSIGNEE_ID, assignedToUsername: 'assignee' });
    fixture.detectChanges();
    html = fixture.nativeElement as HTMLElement;
    expect(html.textContent).toContain('Currently assigned to assignee.');
    expect(html.querySelector('.assignment-form .primary-small')?.textContent).toContain('Reassign');
    expect(html.querySelector('.secondary-small')?.textContent).toContain('Unassign');
    const assignedOption = html.querySelector<HTMLOptionElement>(`option[value="${ASSIGNEE_ID}"]`);
    expect(assignedOption?.disabled).toBe(true);
    page.assigneeId.setValue(ASSIGNEE_ID);
    expect(page.canSubmitAssignment).toBe(false);
  });

  it('keeps assignment pagination totals accurate after excluding the current user', () => {
    const userApi = TestBed.inject(UserApiService);
    const list = vi.spyOn(userApi, 'listAssignableUsers').mockImplementation((page = 0) => of({
      content: [{ id: `employee-${page}`, username: `employee-${page}` }], totalElements: 201, totalPages: 3,
      number: page, size: 100, first: page === 0, last: page === 2,
    }));
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    page.task.set({ ...task, createdBy: CREATOR_ID, assignedTo: null, assignedToUsername: null });
    page.loadEmployees(0);
    fixture.detectChanges();
    const html = fixture.nativeElement as HTMLElement;
    expect(html.querySelector('.directory-page-controls')?.textContent).toContain('Page 1 of 3');
    html.querySelector<HTMLButtonElement>('.directory-page-controls button:last-child')!.click();
    expect(list).toHaveBeenLastCalledWith(1, 100);
    expect(page.employeePage()).toBe(1);
    expect(page.employeeTotalPages()).toBe(3);
  });

  it('shows loading, empty and error states for assignment choices', () => {
    const response = new Subject<{ content: never[]; totalElements: number; totalPages: number; number: number; size: number; first: boolean; last: boolean }>();
    vi.spyOn(TestBed.inject(UserApiService), 'listAssignableUsers').mockReturnValue(response);
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    page.task.set({ ...task, createdBy: CREATOR_ID, assignedTo: null, assignedToUsername: null });
    page.loadEmployees(0);
    fixture.detectChanges();
    let html = fixture.nativeElement as HTMLElement;
    expect(html.textContent).toContain('Loading employees');
    response.next({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 100, first: true, last: true });
    response.complete();
    fixture.detectChanges();
    html = fixture.nativeElement as HTMLElement;
    expect(html.textContent).toContain('No other employees are available');
    expect(html.querySelector('.directory-page-controls')).toBeNull();
    page.task.set({ ...task, createdBy: CREATOR_ID, assignedTo: ASSIGNEE_ID, assignedToUsername: 'assignee' });
    fixture.detectChanges();
    expect(html.querySelector('.assignment-controls .secondary-small')?.textContent).toContain('Unassign');

    vi.spyOn(TestBed.inject(UserApiService), 'listAssignableUsers').mockReturnValue(throwError(() => new HttpErrorResponse({ status: 500 })));
    page.loadEmployees(0);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).textContent).toContain('Available employees could not be loaded');
  });

  it('uses the selected employee identifier internally when assigning', () => {
    page.profile.set({ id: 'another-user', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    page.task.set({ ...task, assignedTo: null, assignedToUsername: null });
    page.assigneeId.setValue(ASSIGNEE_ID);
    let submitted: string | null | undefined;
    vi.spyOn(TestBed.inject(TaskApiService), 'assignTask').mockImplementation((_id, _version, assignee) => {
      submitted = assignee;
      return of(new HttpResponse({ body: task }));
    });
    page.assignExistingUser();
    expect(submitted).toBe(ASSIGNEE_ID);
  });

  it('lets a USER creator select another employee and assigns through the versioned API', () => {
    page.profile.set({ id: CREATOR_ID, username: 'creator', role: 'USER', passwordChangeRequired: false });
    page.task.set({ ...task, status: 'PENDING', createdBy: CREATOR_ID, assignedTo: null, assignedToUsername: null });
    page.loadEmployees(0);
    page.assigneeId.setValue(ASSIGNEE_ID);
    const assignTask = vi.spyOn(TestBed.inject(TaskApiService), 'assignTask')
      .mockReturnValue(of(new HttpResponse({ body: { ...task, assignedTo: ASSIGNEE_ID, version: 3 } })));

    page.assignExistingUser();

    expect(page.employees().map((employee) => employee.username)).toContain('assignee');
    expect(assignTask).toHaveBeenCalledWith(TASK_ID, 2, ASSIGNEE_ID);
  });

  it('sends the current version when advancing status and applies the returned task', () => {
    const update = { ...task, status: 'IN_PROGRESS' as const, version: 3 };
    const changeStatus = vi.spyOn(TestBed.inject(TaskApiService), 'changeStatus')
      .mockReturnValue(of(new HttpResponse({ body: update })));
    page.profile.set({ id: ASSIGNEE_ID, username: 'assignee', role: 'USER', passwordChangeRequired: false });
    page.changeStatus('IN_PROGRESS');
    expect(changeStatus).toHaveBeenCalledWith(TASK_ID, 2, 'IN_PROGRESS');
    expect(page.task()?.version).toBe(3);
  });

  it('requires explicit confirmation before deleting and sends the current version', () => {
    const deleteTask = vi.spyOn(TestBed.inject(TaskApiService), 'deleteTask')
      .mockReturnValue(of(new HttpResponse<void>({ status: 204 })));
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    page.profile.set({ id: 'another-user', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    fixture.detectChanges();
    const html = fixture.nativeElement as HTMLElement;
    expect(html.querySelector('.confirm-dialog')).toBeNull();
    html.querySelector<HTMLButtonElement>('.danger-action')!.click();
    fixture.detectChanges();
    expect(html.querySelector('.confirm-dialog')).not.toBeNull();
    expect(deleteTask).not.toHaveBeenCalled();
    html.querySelector<HTMLButtonElement>('.delete-confirm')!.click();
    expect(deleteTask).toHaveBeenCalledWith(TASK_ID, 2);
    expect(navigate).toHaveBeenCalled();
  });
});
