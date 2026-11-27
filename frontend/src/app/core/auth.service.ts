import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { API_BASE_URL } from './api-config';
import { ChangePasswordRequest, LoginRequest, TokenResponse, UserProfile } from './api.models';

const ACCESS_TOKEN_KEY = 'task-management.access-token';

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = inject(API_BASE_URL);

  login(credentials: LoginRequest): Observable<TokenResponse> {
    return this.http.post<TokenResponse>(`${this.apiBaseUrl}/api/v1/auth/login`, credentials).pipe(
      tap((response) => sessionStorage.setItem(ACCESS_TOKEN_KEY, response.accessToken)),
    );
  }

  currentUser(): Observable<UserProfile> {
    return this.http.get<UserProfile>(`${this.apiBaseUrl}/api/v1/users/me`);
  }

  logout(): Observable<void> {
    return this.http.post<void>(`${this.apiBaseUrl}/api/v1/auth/logout`, {});
  }

  changePassword(request: ChangePasswordRequest): Observable<void> {
    return this.http.post<void>(`${this.apiBaseUrl}/api/v1/auth/change-password`, request);
  }

  accessToken(): string | null {
    return sessionStorage.getItem(ACCESS_TOKEN_KEY);
  }

  hasSession(): boolean {
    return this.accessToken() !== null;
  }

  clearSession(): void {
    sessionStorage.removeItem(ACCESS_TOKEN_KEY);
  }
}
