import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from './api-config';
import { AssignableUserPage, UserCreateRequest, UserPage, UserResponse } from './api.models';

@Injectable({ providedIn: 'root' })
export class UserApiService {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = inject(API_BASE_URL);

  listUsers(page = 0, size = 100): Observable<UserPage> {
    const params = new HttpParams().set('page', page).set('size', size);
    return this.http.get<UserPage>(`${this.apiBaseUrl}/api/v1/users`, { params });
  }

  listAssignableUsers(page = 0, size = 100): Observable<AssignableUserPage> {
    const params = new HttpParams().set('page', page).set('size', size);
    return this.http.get<AssignableUserPage>(`${this.apiBaseUrl}/api/v1/users/assignable`, { params });
  }

  createUser(request: UserCreateRequest): Observable<UserResponse> {
    return this.http.post<UserResponse>(`${this.apiBaseUrl}/api/v1/users`, request);
  }
}
