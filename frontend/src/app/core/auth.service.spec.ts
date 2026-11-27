import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { API_BASE_URL } from './api-config';
import { AuthService } from './auth.service';

describe('AuthService session lifecycle', () => {
  let auth: AuthService;
  let http: HttpTestingController;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: API_BASE_URL, useValue: 'http://localhost:8080' }],
    });
    auth = TestBed.inject(AuthService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('revokes the active session, clears it after successful logout, and supports a later login', () => {
    auth.login({ username: 'casey', password: 'first-secret' }).subscribe();
    http.expectOne('http://localhost:8080/api/v1/auth/login').flush({ accessToken: 'first-token', tokenType: 'Bearer', expiresIn: 900 });
    expect(auth.accessToken()).toBe('first-token');

    auth.logout().subscribe(() => auth.clearSession());
    const logout = http.expectOne('http://localhost:8080/api/v1/auth/logout');
    expect(logout.request.method).toBe('POST');
    expect(logout.request.body).toEqual({});
    logout.flush(null);
    expect(auth.hasSession()).toBe(false);

    auth.login({ username: 'casey', password: 'second-secret' }).subscribe();
    http.expectOne('http://localhost:8080/api/v1/auth/login').flush({ accessToken: 'second-token', tokenType: 'Bearer', expiresIn: 900 });
    expect(auth.accessToken()).toBe('second-token');
  });

  it('posts only the current and new passwords to the self-service endpoint', () => {
    let completed = false;
    auth.changePassword({ currentPassword: 'old-password-value', newPassword: 'new-password-value' }).subscribe(() => completed = true);
    const request = http.expectOne('http://localhost:8080/api/v1/auth/change-password');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual({ currentPassword: 'old-password-value', newPassword: 'new-password-value' });
    request.flush(null, { status: 204, statusText: 'No Content' });
    expect(completed).toBe(true);
  });
});
