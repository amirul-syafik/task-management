import { Component, DestroyRef, OnInit, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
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

  readonly profile = signal<UserProfile | null>(null);
  readonly profileError = signal(false);
  readonly logoutError = signal(false);
  readonly isLoggingOut = signal(false);
  readonly mobileNavigationOpen = signal(false);

  ngOnInit(): void {
    this.auth.currentUser().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (profile) => this.profile.set(profile),
      error: () => this.profileError.set(true),
    });
  }

  signOut(): void {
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

  changePassword(): void {
    void this.router.navigateByUrl('/app/password-change');
  }

  closeMobileNavigation(): void {
    this.mobileNavigationOpen.set(false);
  }

  get initials(): string {
    const username = this.profile()?.username ?? '';
    return username.slice(0, 2).toUpperCase();
  }
}
