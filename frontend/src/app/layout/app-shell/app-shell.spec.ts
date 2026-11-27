import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { AuthService } from '../../core/auth.service';
import { AppShell } from './app-shell';

describe('AppShell account actions', () => {
  let fixture: ComponentFixture<AppShell>;
  let auth: { currentUser: ReturnType<typeof vi.fn> };
  let router: Router;

  async function render(role: 'ADMIN' | 'USER'): Promise<HTMLElement> {
    auth.currentUser.mockReturnValue(of({
      id: 'account-id', username: role === 'ADMIN' ? 'admin' : 'member', role, passwordChangeRequired: false,
    }));
    fixture = TestBed.createComponent(AppShell);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(async () => {
    auth = { currentUser: vi.fn() };
    await TestBed.configureTestingModule({
      imports: [AppShell],
      providers: [provideRouter([]), { provide: AuthService, useValue: auth }],
    }).compileComponents();
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
  });

  it.each(['ADMIN', 'USER'] as const)('shows Change password to %s accounts', async (role) => {
    const html = await render(role);
    expect(html.querySelector<HTMLButtonElement>('.change-password-button')?.textContent?.trim()).toBe('Change password');
    (html.querySelector('.change-password-button') as HTMLButtonElement).click();
    expect(router.navigateByUrl).toHaveBeenCalledWith('/app/password-change');
  });
});
