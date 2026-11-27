import { TestBed } from '@angular/core/testing';
import { GuardResult, Router, UrlTree, provideRouter } from '@angular/router';
import { firstValueFrom, Observable, of, throwError } from 'rxjs';
import { AuthService } from './auth.service';
import { passwordChangeGuard } from './password-change.guard';
import { vi } from 'vitest';

describe('passwordChangeGuard', () => {
  let auth: { currentUser: ReturnType<typeof vi.fn> };
  let router: Router;

  beforeEach(() => {
    auth = { currentUser: vi.fn() };
    TestBed.configureTestingModule({ providers: [provideRouter([]), { provide: AuthService, useValue: auth as unknown as AuthService }] });
    router = TestBed.inject(Router);
  });

  it('redirects a temporary-password account from business routes to password change', async () => {
    auth.currentUser.mockReturnValue(of({ id: 'account-id', username: 'casey', role: 'USER', passwordChangeRequired: true }));
    const result = await TestBed.runInInjectionContext(() => firstValueFrom(
      passwordChangeGuard({} as never, { url: '/app/tasks' } as never) as Observable<GuardResult>,
    ));

    expect(router.serializeUrl(result as UrlTree)).toBe('/app/password-change');
  });

  it('allows direct navigation to password change and sends profile failures to login', async () => {
    auth.currentUser.mockReturnValue(of({ id: 'account-id', username: 'casey', role: 'USER', passwordChangeRequired: true }));
    const passwordRoute = await TestBed.runInInjectionContext(() => firstValueFrom(
      passwordChangeGuard({} as never, { url: '/app/password-change' } as never) as Observable<GuardResult>,
    ));
    expect(passwordRoute).toBe(true);

    auth.currentUser.mockReturnValue(throwError(() => new Error('profile unavailable')));
    const ordinaryRoute = await TestBed.runInInjectionContext(() => firstValueFrom(
      passwordChangeGuard({} as never, { url: '/app/tasks' } as never) as Observable<GuardResult>,
    ));
    expect(router.serializeUrl(ordinaryRoute as UrlTree)).toBe('/login');
  });
});
