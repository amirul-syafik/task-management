import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { TaskResponse, UserProfile } from '../../core/api.models';
import { TaskTable } from './task-table';

const task: TaskResponse = {
  id: 'raw-task-uuid', title: 'Review deployment plan', description: 'Review the production rollout sequence.',
  status: 'PENDING', priority: 'MEDIUM', createdBy: 'creator-uuid', createdByUsername: 'creator',
  assignedTo: 'assignee-uuid', assignedToUsername: 'assignee', dueDate: null,
  createdAt: '2026-06-01T00:00:00Z', updatedAt: '2026-06-01T00:00:00Z', version: 0,
};

describe('TaskTable navigation and action permissions', () => {
  let fixture: ComponentFixture<TaskTable>;
  let table: TaskTable;

  async function render(profile: UserProfile): Promise<HTMLElement> {
    fixture.componentRef.setInput('tasks', [task]);
    fixture.componentRef.setInput('profile', profile);
    fixture.detectChanges();
    await fixture.whenStable();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [TaskTable], providers: [provideRouter([])] }).compileComponents();
    fixture = TestBed.createComponent(TaskTable);
    table = fixture.componentInstance;
  });

  it('renders the title as text aligned with its description, not as a navigation link', async () => {
    const html = await render({ id: 'creator-uuid', username: 'creator', role: 'USER', passwordChangeRequired: false });
    expect(html.querySelector('.task-title')?.textContent).toBe('Review deployment plan');
    expect(html.querySelector('.task-title a')).toBeNull();
    expect(html.querySelector('.task-description')?.textContent).toBe(task.description);
    expect(html.querySelectorAll('a[href*="/app/tasks/"]')).toHaveLength(1);
  });

  it('shows Details to authorized viewers even when they cannot edit or delete', async () => {
    const html = await render({ id: 'assignee-uuid', username: 'assignee', role: 'USER', passwordChangeRequired: false });
    const details = html.querySelector<HTMLAnchorElement>('.details-action');
    expect(details?.textContent?.trim()).toBe('Details');
    expect(details?.getAttribute('aria-label')).toBe('View details for Review deployment plan');
    expect(details?.getAttribute('href')).toContain('/app/tasks/raw-task-uuid');
    expect(details?.getAttribute('href')).not.toContain('edit=true');
    expect(html.querySelector('.delete-action')).toBeNull();
  });

  it('shows Delete only to the creator and ADMIN, preserving separate controls', async () => {
    let html = await render({ id: 'creator-uuid', username: 'creator', role: 'USER', passwordChangeRequired: false });
    expect(html.querySelector('.delete-action')).not.toBeNull();
    expect(html.querySelector('.details-action')).not.toBeNull();
    html = await render({ id: 'admin-uuid', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    expect(html.querySelector('.delete-action')).not.toBeNull();
    html = await render({ id: 'assignee-uuid', username: 'assignee', role: 'USER', passwordChangeRequired: false });
    expect(html.querySelector('.delete-action')).toBeNull();
  });

  it('matches lifecycle deletion permissions for PENDING, IN_PROGRESS and COMPLETED tasks', async () => {
    let html = await render({ id: 'creator-uuid', username: 'creator', role: 'USER', passwordChangeRequired: false });
    expect(html.querySelector('.delete-action')).not.toBeNull();
    fixture.componentRef.setInput('tasks', [{ ...task, status: 'IN_PROGRESS' }]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.delete-action')).toBeNull();
    fixture.componentRef.setInput('profile', { id: 'admin', username: 'admin', role: 'ADMIN', passwordChangeRequired: false });
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.delete-action')).not.toBeNull();
    fixture.componentRef.setInput('tasks', [{ ...task, status: 'COMPLETED' }]);
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('.delete-action')).toBeNull();
  });

  it('opens details from Details, while clicking the row itself does not navigate', async () => {
    const html = await render({ id: 'creator-uuid', username: 'creator', role: 'USER', passwordChangeRequired: false });
    const navigation = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    html.querySelector<HTMLTableRowElement>('tbody tr')!.click();
    expect(navigation).not.toHaveBeenCalled();
    html.querySelector<HTMLAnchorElement>('.details-action')!.click();
    expect(navigation).toHaveBeenCalledTimes(1);
  });

  it('keeps Delete separate from Details navigation', async () => {
    const html = await render({ id: 'creator-uuid', username: 'creator', role: 'USER', passwordChangeRequired: false });
    const emitted = vi.fn();
    table.deleteRequested.subscribe(emitted);
    const navigation = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);

    html.querySelector<HTMLButtonElement>('.delete-action')!.click();

    expect(emitted).toHaveBeenCalledWith(task);
    expect(navigation).not.toHaveBeenCalled();
  });

  it('does not render Edit or a three-dot menu in the list', async () => {
    const html = await render({ id: 'creator-uuid', username: 'creator', role: 'USER', passwordChangeRequired: false });
    expect(html.querySelector('.edit-action')).toBeNull();
    expect(html.querySelector('[aria-label*="More"], [aria-label*="menu"], [role="menu"]')).toBeNull();
    expect(html.textContent).not.toContain('raw-task-uuid');
    expect(html.textContent).not.toContain('creator-uuid');
  });
});
