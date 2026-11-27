import { provideRouter, Router } from '@angular/router';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';
import { vi } from 'vitest';
import { AuthService } from '../../core/auth.service';
import { PasswordChangePage } from './password-change-page';

describe('PasswordChangePage', () => {
  let fixture: ComponentFixture<PasswordChangePage>;
  let auth: {
    currentUser: ReturnType<typeof vi.fn>;
    changePassword: ReturnType<typeof vi.fn>;
    clearSession: ReturnType<typeof vi.fn>;
  };
  let router: Router;

  beforeEach(async () => {
    auth = {
      currentUser: vi.fn().mockReturnValue(of({ id: 'account-id', username: 'casey', role: 'USER', passwordChangeRequired: false })),
      changePassword: vi.fn().mockReturnValue(of(void 0)),
      clearSession: vi.fn(),
    };
    await TestBed.configureTestingModule({
      imports: [PasswordChangePage],
      providers: [provideRouter([]), { provide: AuthService, useValue: auth as unknown as AuthService }],
    }).compileComponents();
    fixture = TestBed.createComponent(PasswordChangePage);
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigate').mockResolvedValue(true);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    fixture.detectChanges();
  });

  it('requires matching confirmation and does not submit an invalid form', () => {
    fixture.componentInstance.form.setValue({
      currentPassword: 'temporary-password',
      newPassword: 'new-secure-password',
      confirmPassword: 'different-password',
    });

    fixture.componentInstance.submit();

    expect(fixture.componentInstance.form.hasError('passwordMismatch')).toBe(true);
    expect(auth.changePassword).not.toHaveBeenCalled();
  });

  it('posts password change, clears local session, and redirects to login on success', () => {
    fixture.componentInstance.form.setValue({
      currentPassword: 'temporary-password',
      newPassword: 'new-secure-password',
      confirmPassword: 'new-secure-password',
    });

    fixture.componentInstance.submit();

    expect(auth.changePassword).toHaveBeenCalledWith({
      currentPassword: 'temporary-password',
      newPassword: 'new-secure-password',
    });
    expect(auth.clearSession).toHaveBeenCalled();
    expect(router.navigate).toHaveBeenCalledWith(['/login'], { queryParams: { passwordChanged: 'true' } });
    expect(fixture.componentInstance.form.getRawValue()).toEqual({ currentPassword: '', newPassword: '', confirmPassword: '' });
  });

  it('shows a safe incorrect-current-password message', () => {
    auth.changePassword.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 400, error: { code: 'CURRENT_PASSWORD_INVALID' } })));
    fixture.componentInstance.form.setValue({
      currentPassword: 'wrong-password',
      newPassword: 'new-secure-password',
      confirmPassword: 'new-secure-password',
    });

    fixture.componentInstance.submit();

    expect(fixture.componentInstance.errorMessage()).toBe('The current password is incorrect.');
    expect(auth.clearSession).not.toHaveBeenCalled();
  });

  it('prevents duplicate password-change submissions while the request is pending', () => {
    const pending = new Subject<void>();
    auth.changePassword.mockReturnValue(pending);
    fixture.componentInstance.form.setValue({
      currentPassword: 'temporary-password',
      newPassword: 'new-secure-password',
      confirmPassword: 'new-secure-password',
    });

    fixture.componentInstance.submit();
    fixture.componentInstance.submit();

    expect(auth.changePassword).toHaveBeenCalledTimes(1);
    expect(fixture.componentInstance.isSubmitting()).toBe(true);
    pending.next();
    pending.complete();
  });

  it('does not render a redundant sign-out control on the password-change page', () => {
    expect(fixture.nativeElement.querySelector('.sign-out')).toBeNull();
    expect(fixture.nativeElement.querySelector('.sign-out-item')).toBeNull();
    expect(fixture.nativeElement.querySelector('.secondary-action')).not.toBeNull();
  });

  it('keeps mandatory users from cancelling and exposes logout', () => {
    auth.currentUser.mockReturnValue(of({ id: 'account-id', username: 'casey', role: 'USER', passwordChangeRequired: true }));
    fixture.destroy();
    fixture = TestBed.createComponent(PasswordChangePage);
    fixture.detectChanges();

    expect(fixture.componentInstance.isMandatory).toBe(true);
    expect(fixture.componentInstance.canCancel).toBe(false);
    expect(fixture.nativeElement.querySelector('.secondary-action')).toBeNull();
    expect(fixture.nativeElement.querySelector('.sign-out')).toBeNull();
    expect(fixture.nativeElement.querySelector('.sign-out-item')).toBeNull();
  });
});
