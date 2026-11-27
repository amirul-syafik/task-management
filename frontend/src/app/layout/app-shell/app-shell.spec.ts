import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter, Router, UrlTree } from '@angular/router';
import { of } from 'rxjs';
import { vi } from 'vitest';
import { AuthService } from '../../core/auth.service';
import { AppShell } from './app-shell';

describe('AppShell account navigation', () => {
  let fixture: ComponentFixture<AppShell>;
  let auth: {
    currentUser: ReturnType<typeof vi.fn>;
    logout: ReturnType<typeof vi.fn>;
    clearSession: ReturnType<typeof vi.fn>;
  };
  let router: Router;

  async function render(role: 'ADMIN' | 'USER', passwordChangeRequired = false): Promise<HTMLElement> {
    auth.currentUser.mockReturnValue(of({
      id: 'account-id', username: role === 'ADMIN' ? 'admin' : 'casey', role, passwordChangeRequired,
    }));
    fixture = TestBed.createComponent(AppShell);
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  beforeEach(async () => {
    auth = {
      currentUser: vi.fn(),
      logout: vi.fn().mockReturnValue(of(void 0)),
      clearSession: vi.fn(),
    };
    await TestBed.configureTestingModule({
      imports: [AppShell],
      providers: [provideRouter([]), { provide: AuthService, useValue: auth }],
    }).compileComponents();
    router = TestBed.inject(Router);
    vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
  });

  it.each([
    ['ADMIN', 'admin', 'Administrator'],
    ['USER', 'casey', 'Employee'],
  ] as const)('shows the %s username and human-readable role', async (role, username, label) => {
    const html = await render(role);
    const trigger = html.querySelector<HTMLButtonElement>('.account-trigger');
    expect(trigger?.textContent).toContain(username);
    expect(trigger?.textContent).toContain(label);
    expect(trigger?.getAttribute('aria-expanded')).toBe('false');
  });

  it('opens the account dropdown and closes it when clicking outside', async () => {
    const html = await render('USER');
    const trigger = html.querySelector<HTMLButtonElement>('.account-trigger')!;
    trigger.click();
    fixture.detectChanges();
    expect(html.querySelector('[role="menu"]')).not.toBeNull();
    expect(trigger.getAttribute('aria-expanded')).toBe('true');

    document.body.dispatchEvent(new MouseEvent('click', { bubbles: true }));
    fixture.detectChanges();
    expect(html.querySelector('[role="menu"]')).toBeNull();
    expect(trigger.getAttribute('aria-expanded')).toBe('false');
  });

  it('supports Escape dismissal and restores focus to the account trigger', async () => {
    const html = await render('USER');
    const trigger = html.querySelector<HTMLButtonElement>('.account-trigger')!;
    trigger.click();
    fixture.detectChanges();
    html.querySelector<HTMLElement>('[role="menuitem"]')!.focus();

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(html.querySelector('[role="menu"]')).toBeNull();
    expect(document.activeElement).toBe(trigger);
  });

  it('moves focus through account actions with arrow keys', async () => {
    const html = await render('USER');
    const trigger = html.querySelector<HTMLButtonElement>('.account-trigger')!;
    trigger.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
    const items = html.querySelectorAll<HTMLElement>('[role="menuitem"]');
    expect(document.activeElement).toBe(items[0]);

    items[0].dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
    fixture.detectChanges();
    expect(document.activeElement).toBe(items[1]);
  });

  it('navigates to password change and closes the dropdown', async () => {
    const html = await render('USER');
    html.querySelector<HTMLButtonElement>('.account-trigger')!.click();
    fixture.detectChanges();
    html.querySelector<HTMLAnchorElement>('[role="menuitem"][routerLink="/app/password-change"]')!.click();
    fixture.detectChanges();

    const target = vi.mocked(router.navigateByUrl).mock.calls[0][0] as UrlTree;
    expect(router.serializeUrl(target)).toBe('/app/password-change');
    expect(html.querySelector('[role="menu"]')).toBeNull();
  });

  it('uses the existing logout flow from the account dropdown', async () => {
    const html = await render('ADMIN');
    html.querySelector<HTMLButtonElement>('.account-trigger')!.click();
    fixture.detectChanges();
    html.querySelector<HTMLButtonElement>('.sign-out-item')!.click();
    fixture.detectChanges();

    expect(auth.logout).toHaveBeenCalledTimes(1);
    expect(auth.clearSession).toHaveBeenCalledTimes(1);
    expect(router.navigateByUrl).toHaveBeenCalledWith('/login');
    expect(html.querySelector('[role="menu"]')).toBeNull();
  });

  it('keeps sign out available but hides business navigation for mandatory password changes', async () => {
    const html = await render('USER', true);
    expect(html.querySelector('.primary-nav')).toBeNull();
    expect(html.querySelector('.workspace-switcher')).toBeNull();
    expect(html.querySelector('.profile-button')).toBeNull();

    html.querySelector<HTMLButtonElement>('.account-trigger')!.click();
    fixture.detectChanges();
    expect(html.querySelector('.sign-out-item')).not.toBeNull();
    expect(html.querySelector('.account-menu-identity')?.textContent).toContain('Employee');
  });

  it('shows the account password-change breadcrumb and removes the unused search control', async () => {
    await render('USER');
    fixture.componentInstance.currentUrl.set('/app/password-change');
    fixture.detectChanges();
    const html = fixture.nativeElement as HTMLElement;
    expect(html.querySelector('.breadcrumbs')?.textContent).toContain('Account');
    expect(html.querySelector('.breadcrumbs')?.textContent).toContain('Change password');
    expect(html.textContent).not.toContain('Search tasks');
    expect(html.querySelector('.search-shortcut')).toBeNull();
    expect(html.querySelector('.connection-indicator')).toBeNull();
  });

  it('removes the former sidebar account controls', async () => {
    const html = await render('ADMIN');
    expect(html.querySelector('.profile-button')).toBeNull();
    expect(html.querySelector('.profile-actions')).toBeNull();
    expect(html.querySelector('.sidebar .sign-out-button')).toBeNull();
    expect(html.querySelector('.sidebar .change-password-button')).toBeNull();
  });
});
