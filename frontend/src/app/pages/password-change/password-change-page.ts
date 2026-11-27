import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, OnDestroy, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AbstractControl, FormControl, FormGroup, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../../core/auth.service';
import { UserProfile } from '../../core/api.models';
import { passwordPolicyValidators } from '../../core/password-policy';

@Component({
  selector: 'app-password-change-page',
  imports: [ReactiveFormsModule],
  templateUrl: './password-change-page.html',
  styleUrl: './password-change-page.scss',
})
export class PasswordChangePage implements OnDestroy {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly profile = signal<UserProfile | null>(null);
  readonly isProfileLoading = signal(true);
  readonly profileError = signal('');
  readonly isSubmitting = signal(false);
  readonly isLoggingOut = signal(false);
  readonly errorMessage = signal('');
  readonly currentVisible = signal(false);
  readonly newVisible = signal(false);
  readonly confirmationVisible = signal(false);
  readonly form = new FormGroup({
    currentPassword: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    newPassword: new FormControl('', { nonNullable: true, validators: passwordPolicyValidators() }),
    confirmPassword: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
  }, { validators: passwordRelationshipValidator });

  constructor() {
    this.auth.currentUser().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (profile) => {
        this.profile.set(profile);
        this.isProfileLoading.set(false);
      },
      error: () => {
        this.isProfileLoading.set(false);
        this.profileError.set('Your account could not be verified. Sign in again or retry when the API is available.');
      },
    });
  }

  get isMandatory(): boolean {
    return this.profile()?.passwordChangeRequired === true;
  }

  get canCancel(): boolean {
    return !this.isProfileLoading() && this.profile() !== null && !this.isMandatory;
  }

  submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.isSubmitting() || this.isProfileLoading() || !this.profile()) return;
    this.errorMessage.set('');
    this.isSubmitting.set(true);
    const { currentPassword, newPassword } = this.form.getRawValue();
    this.auth.changePassword({ currentPassword, newPassword }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.form.reset();
        this.auth.clearSession();
        void this.router.navigate(['/login'], { queryParams: { passwordChanged: 'true' } });
      },
      error: (error: unknown) => {
        this.isSubmitting.set(false);
        if (error instanceof HttpErrorResponse && error.status === 400) {
          const code = error.error?.code;
          this.errorMessage.set(code === 'CURRENT_PASSWORD_INVALID'
            ? 'The current password is incorrect.'
            : code === 'PASSWORD_UNCHANGED'
              ? 'Choose a new password that differs from your current password.'
              : 'Check the password requirements and try again.');
        } else if (error instanceof HttpErrorResponse && error.status === 409) {
          this.errorMessage.set('Another password change completed first. Sign in again with the new password.');
        } else if (error instanceof HttpErrorResponse && error.status === 401) {
          this.auth.clearSession();
          void this.router.navigateByUrl('/login');
        } else if (error instanceof HttpErrorResponse && error.status === 0) {
          this.errorMessage.set('The API could not be reached. Check your connection and try again.');
        } else {
          this.errorMessage.set('The password could not be changed. Please try again.');
        }
      },
    });
  }

  cancel(): void {
    if (!this.canCancel || this.isSubmitting()) return;
    this.form.reset();
    void this.router.navigateByUrl('/app/dashboard');
  }

  signOut(): void {
    if (this.isLoggingOut()) return;
    this.isLoggingOut.set(true);
    this.auth.logout().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.form.reset();
        this.auth.clearSession();
        void this.router.navigateByUrl('/login');
      },
      error: (error: unknown) => {
        if (error instanceof HttpErrorResponse && error.status === 401) {
          this.form.reset();
          this.auth.clearSession();
          void this.router.navigateByUrl('/login');
          return;
        }
        this.isLoggingOut.set(false);
        this.errorMessage.set('Could not revoke this session. Check the API connection and try again.');
      },
    });
  }

  ngOnDestroy(): void {
    this.form.reset();
  }
}

function passwordRelationshipValidator(control: AbstractControl): ValidationErrors | null {
  const current = control.get('currentPassword')?.value as string | undefined;
  const fresh = control.get('newPassword')?.value as string | undefined;
  const confirmation = control.get('confirmPassword')?.value as string | undefined;
  const errors: ValidationErrors = {};
  if (fresh && current && fresh === current) errors['newPasswordMustDiffer'] = true;
  if (confirmation && fresh !== confirmation) errors['passwordMismatch'] = true;
  return Object.keys(errors).length > 0 ? errors : null;
}
