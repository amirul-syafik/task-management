import { afterNextRender, Component, DestroyRef, ElementRef, HostListener, Injector, OnInit, ViewChild, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, NavigationStart, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';
import { AuthService } from '../../core/auth.service';
import { UserProfile } from '../../core/api.models';

@Component({
  selector: 'app-shell',
  imports: [RouterLink, RouterLinkActive, RouterOutlet],
  templateUrl: './app-shell.html',
  styleUrl: './app-shell.scss',
})
export class AppShell implements OnInit {
  private readonly auth = inject(AuthService);
  protected readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);
  private readonly injector = inject(Injector);

  readonly profile = signal<UserProfile | null>(null);
  readonly currentUrl = signal(this.router.url);
  readonly profileError = signal(false);
  readonly logoutError = signal(false);
  readonly isLoggingOut = signal(false);
  readonly mobileNavigationOpen = signal(false);
  readonly accountMenuOpen = signal(false);

  @ViewChild('accountTrigger') private accountTrigger?: ElementRef<HTMLButtonElement>;
  @ViewChild('accountMenu') private accountMenu?: ElementRef<HTMLElement>;

  ngOnInit(): void {
    this.router.events.pipe(
      filter((event) => event instanceof NavigationStart),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe(() => {
      this.closeAccountMenu();
      this.closeMobileNavigation();
    });
    this.router.events.pipe(
      filter((event) => event instanceof NavigationEnd),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((event) => this.currentUrl.set(event.urlAfterRedirects));
    this.auth.currentUser().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (profile) => this.profile.set(profile),
      error: () => this.profileError.set(true),
    });
  }

  signOut(): void {
    this.closeAccountMenu();
    this.isLoggingOut.set(true);
    this.logoutError.set(false);
    this.auth.logout().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.auth.clearSession();
        void this.router.navigateByUrl('/login');
      },
      error: () => {
        this.isLoggingOut.set(false);
        this.logoutError.set(true);
      },
    });
  }

  toggleAccountMenu(): void {
    this.accountMenuOpen.update((open) => !open);
  }

  onAccountTriggerKeydown(event: KeyboardEvent): void {
    if (event.key !== 'ArrowDown') return;
    event.preventDefault();
    this.accountMenuOpen.set(true);
    afterNextRender(() => this.focusMenuItem(0), { injector: this.injector });
  }

  onAccountMenuKeydown(event: KeyboardEvent): void {
    const items = this.menuItems();
    const index = items.indexOf(document.activeElement as HTMLElement);
    if (event.key === 'Escape') {
      event.preventDefault();
      this.closeAccountMenu(true);
    } else if (event.key === 'ArrowDown') {
      event.preventDefault();
      this.focusMenuItem((index + 1) % items.length);
    } else if (event.key === 'ArrowUp') {
      event.preventDefault();
      this.focusMenuItem((index - 1 + items.length) % items.length);
    } else if (event.key === 'Home') {
      event.preventDefault();
      this.focusMenuItem(0);
    } else if (event.key === 'End') {
      event.preventDefault();
      this.focusMenuItem(items.length - 1);
    }
  }

  @HostListener('document:click', ['$event'])
  closeAccountMenuOnOutsideClick(event: MouseEvent): void {
    const target = event.target;
    if (!(target instanceof Node)) return;
    if (!this.accountTrigger?.nativeElement.contains(target) && !this.accountMenu?.nativeElement.contains(target)) {
      this.closeAccountMenu();
    }
  }

  @HostListener('document:keydown', ['$event'])
  closeAccountMenuOnEscape(event: KeyboardEvent): void {
    if (event.key === 'Escape' && this.accountMenuOpen()) {
      event.preventDefault();
      this.closeAccountMenu(true);
    }
  }

  closeAccountMenu(restoreFocus = false): void {
    if (!this.accountMenuOpen()) return;
    this.accountMenuOpen.set(false);
    if (restoreFocus) afterNextRender(() => this.accountTrigger?.nativeElement.focus(), { injector: this.injector });
  }

  closeMobileNavigation(): void {
    this.mobileNavigationOpen.set(false);
  }

  get isMandatoryPasswordChange(): boolean {
    return this.profile()?.passwordChangeRequired === true;
  }

  get isPasswordChangePage(): boolean {
    return this.currentUrl().split('?')[0] === '/app/password-change';
  }

  get pageLabel(): string {
    if (this.currentUrl().includes('/employees')) return 'Employees';
    if (this.currentUrl().includes('/tasks')) return 'Tasks';
    return 'Overview';
  }

  get roleLabel(): string {
    return this.profile()?.role === 'ADMIN' ? 'Administrator' : 'Employee';
  }

  get initials(): string {
    const username = this.profile()?.username ?? '';
    return username.slice(0, 2).toUpperCase();
  }

  private menuItems(): HTMLElement[] {
    return Array.from(this.accountMenu?.nativeElement.querySelectorAll<HTMLElement>('[role="menuitem"]:not([disabled])') ?? []);
  }

  private focusMenuItem(index: number): void {
    const items = this.menuItems();
    if (items.length > 0) items[Math.max(0, Math.min(index, items.length - 1))].focus();
  }
}
