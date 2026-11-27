import { ComponentFixture, TestBed } from '@angular/core/testing';
import { Observable, of } from 'rxjs';
import { UserPage, UserResponse } from '../../core/api.models';
import { UserApiService } from '../../core/user-api.service';
import { EmployeesPage } from './employees-page';

describe('EmployeesPage', () => {
  let fixture: ComponentFixture<EmployeesPage>;
  let createUser: (request: { username: string; password: string; role?: 'ADMIN' | 'USER' }) => Observable<UserResponse>;
  let listUsers: () => Observable<UserPage>;

  beforeEach(async () => {
    listUsers = () => of({ content: [{ id: 'internal-id', username: 'casey', role: 'USER' as const }], totalElements: 1, totalPages: 1, number: 0, size: 100, first: true, last: true });
    createUser = () => of({ id: 'new-id', username: 'newperson', role: 'USER' as const });
    await TestBed.configureTestingModule({
      imports: [EmployeesPage],
      providers: [{ provide: UserApiService, useValue: { listUsers: () => listUsers(), createUser: (request: { username: string; password: string }) => createUser(request) } }],
    }).compileComponents();
    fixture = TestBed.createComponent(EmployeesPage);
    fixture.detectChanges();
  });

  it('renders usernames and roles without showing account identifiers', () => {
    const page = fixture.nativeElement as HTMLElement;
    expect(page.textContent).toContain('casey');
    expect(page.textContent).toContain('User');
    expect(page.textContent).not.toContain('internal-id');
  });

  it('validates and submits a new normal employee account, then refreshes the directory', () => {
    let submitted: { username: string; password: string; role?: 'ADMIN' | 'USER' } | undefined;
    createUser = (request) => { submitted = request; return of({ id: 'new-id', username: 'newperson', role: request.role ?? 'USER' }); };
    let refreshed = 0;
    listUsers = () => { refreshed++; return of({ content: [], totalElements: 0, totalPages: 0, number: 0, size: 100, first: true, last: true }); };
    const component = fixture.componentInstance;
    component.openCreateModal();
    component.form.setValue({ username: '  newperson ', password: 'long-password-123', role: 'USER' });
    component.createEmployee();
    fixture.detectChanges();

    expect(submitted).toEqual({ username: 'newperson', password: 'long-password-123', role: 'USER' });
    expect(component.successMessage()).toBe('Employee account created.');
    expect(refreshed).toBe(1);
    expect(component.isCreateModalOpen()).toBe(false);
  });

  it('does not submit invalid employee input', () => {
    let called = false;
    createUser = () => { called = true; return of({ id: 'unused', username: 'unused', role: 'USER' as const }); };
    const component = fixture.componentInstance;
    component.form.setValue({ username: '   ', password: 'short', role: 'USER' });
    component.createEmployee();
    expect(called).toBe(false);
    expect(component.form.invalid).toBe(true);
  });

  it('rejects passwords that exceed BCrypt UTF-8 byte limit', () => {
    const component = fixture.componentInstance;
    component.form.setValue({ username: 'employee', password: 'é'.repeat(37), role: 'USER' });
    expect(component.form.controls.password.hasError('bcryptByteLimit')).toBe(true);
  });

  it('opens the employee modal with USER selected and closes on cancel', () => {
    const component = fixture.componentInstance;
    expect(component.form.controls.role.value).toBe('USER');
    component.openCreateModal();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="dialog"]')).not.toBeNull();
    component.closeCreateModal();
    fixture.detectChanges();
    expect((fixture.nativeElement as HTMLElement).querySelector('[role="dialog"]')).toBeNull();
  });

  it('retains the form and modal when account creation fails', async () => {
    const { throwError } = await import('rxjs');
    createUser = () => throwError(() => new Error('unavailable'));
    const component = fixture.componentInstance;
    component.openCreateModal();
    component.form.setValue({ username: 'keep-me', password: 'long-password-123', role: 'ADMIN' });
    component.createEmployee();
    expect(component.isCreateModalOpen()).toBe(true);
    expect(component.form.controls.username.value).toBe('keep-me');
    expect(component.form.controls.role.value).toBe('ADMIN');
    expect(component.createError()).toContain('could not be loaded');
  });
});
