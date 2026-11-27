import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { API_BASE_URL } from './api-config';
import { UserApiService } from './user-api.service';

describe('UserApiService', () => {
  let api: UserApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), { provide: API_BASE_URL, useValue: 'http://localhost:8080' }],
    });
    api = TestBed.inject(UserApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('loads a paginated employee directory from the backend', () => {
    api.listUsers(1, 100).subscribe((page) => expect(page.content[0].username).toBe('sam'));
    const request = http.expectOne((req) => req.url === 'http://localhost:8080/api/v1/users'
      && req.params.get('page') === '1' && req.params.get('size') === '100');
    expect(request.request.method).toBe('GET');
    request.flush({ content: [{ id: 'account-id', username: 'sam', role: 'USER' }], totalElements: 1, totalPages: 1, number: 1, size: 100, first: false, last: true });
  });

  it('loads the minimum safe assignment choices from the authenticated endpoint', () => {
    api.listAssignableUsers(0, 100).subscribe((page) => expect(page.content[0]).toEqual({ id: 'account-id', username: 'sam' }));
    const request = http.expectOne((req) => req.url === 'http://localhost:8080/api/v1/users/assignable'
      && req.params.get('page') === '0' && req.params.get('size') === '100');
    expect(request.request.method).toBe('GET');
    request.flush({ content: [{ id: 'account-id', username: 'sam' }], totalElements: 1, totalPages: 1, number: 0, size: 100, first: true, last: true });
  });

  it('creates a user with only username and password', () => {
    const body = { username: 'sam', password: 'long-password-123' };
    api.createUser(body).subscribe((user) => expect(user).toEqual({ id: 'account-id', username: 'sam', role: 'USER' }));
    const request = http.expectOne('http://localhost:8080/api/v1/users');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual(body);
    request.flush({ id: 'account-id', username: 'sam', role: 'USER' }, { status: 201, statusText: 'Created' });
  });
});
