import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, ElementRef, effect, inject, signal, ViewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { UserApiService } from '../../core/user-api.service';
import { UserPage, UserRole } from '../../core/api.models';
import { passwordPolicyValidators } from '../../core/password-policy';

@Component({
  selector: 'app-employees-page',
  imports: [ReactiveFormsModule],
  templateUrl: './employees-page.html',
  styleUrl: './employees-page.scss',
})
export class EmployeesPage {
  private readonly userApi = inject(UserApiService);
  private readonly destroyRef = inject(DestroyRef);

  readonly page = signal<UserPage | null>(null);
  readonly isLoading = signal(false);
  readonly isCreating = signal(false);
  readonly errorMessage = signal('');
  readonly createError = signal('');
  readonly successMessage = signal('');
  readonly isCreateModalOpen = signal(false);
  readonly pageIndex = signal(0);
  readonly pageSize = 100;
  readonly form = new FormGroup({
    username: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(100)] }),
    password: new FormControl('', { nonNullable: true, validators: passwordPolicyValidators() }),
    role: new FormControl<UserRole>('USER', { nonNullable: true, validators: [Validators.required] }),
  });

  @ViewChild('employeeDialog') private employeeDialog?: ElementRef<HTMLElement>;
  @ViewChild('employeeUsername') private employeeUsername?: ElementRef<HTMLInputElement>;
  private opener: HTMLElement | null = null;

  constructor() {
    effect(() => {
      if (this.isCreateModalOpen()) queueMicrotask(() => this.employeeUsername?.nativeElement.focus());
    });
    this.loadEmployees();
  }

  openCreateModal(): void {
    this.opener = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    this.createError.set('');
    this.isCreateModalOpen.set(true);
  }

  closeCreateModal(): void {
    if (this.isCreating()) return;
    this.isCreateModalOpen.set(false);
    this.opener?.focus();
    this.opener = null;
  }

  trapModalFocus(event: KeyboardEvent): void {
    if (event.key !== 'Tab') return;
    const focusable = this.employeeDialog?.nativeElement.querySelectorAll<HTMLElement>(
      'button:not([disabled]), input:not([disabled]), select:not([disabled]), [href], [tabindex]:not([tabindex="-1"])',
    );
    if (!focusable?.length) return;
    const first = focusable[0];
    const last = focusable[focusable.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first.focus();
    }
  }

  loadEmployees(): void {
    this.isLoading.set(true);
    this.errorMessage.set('');
    this.userApi.listUsers(this.pageIndex(), this.pageSize).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (page) => { this.page.set(page); this.isLoading.set(false); },
      error: (error: unknown) => { this.errorMessage.set(this.apiError(error)); this.isLoading.set(false); },
    });
  }

  createEmployee(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.isCreating()) return;
    this.isCreating.set(true);
    this.createError.set('');
    this.successMessage.set('');
    const value = this.form.getRawValue();
    this.userApi.createUser({ username: value.username.trim(), password: value.password, role: value.role })
      .pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
        next: () => {
          this.isCreating.set(false);
          this.form.reset({ username: '', password: '', role: 'USER' });
          this.isCreateModalOpen.set(false);
          this.opener?.focus();
          this.opener = null;
          this.successMessage.set('Employee account created.');
          this.pageIndex.set(0);
          this.loadEmployees();
        },
        error: (error: unknown) => {
          this.isCreating.set(false);
          if (error instanceof HttpErrorResponse && error.status === 409) {
            this.createError.set('That username is already in use.');
          } else if (error instanceof HttpErrorResponse && error.status === 403) {
            this.createError.set('Your account is not permitted to create employee accounts.');
          } else {
            this.createError.set(this.apiError(error));
          }
        },
      });
  }

  previousPage(): void {
    if (!this.page() || this.page()!.first) return;
    this.pageIndex.update((index) => index - 1);
    this.loadEmployees();
  }

  nextPage(): void {
    if (!this.page() || this.page()!.last) return;
    this.pageIndex.update((index) => index + 1);
    this.loadEmployees();
  }

  private apiError(error: unknown): string {
    if (error instanceof HttpErrorResponse && error.status === 0) {
      return 'The task service could not be reached. Check the API connection and try again.';
    }
    return 'Employee information could not be loaded. Please try again.';
  }
}
