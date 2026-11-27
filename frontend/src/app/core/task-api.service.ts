import { HttpClient, HttpHeaders, HttpParams, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, tap } from 'rxjs';
import { signal } from '@angular/core';
import { API_BASE_URL } from './api-config';
import { TaskAssigneeRequest, TaskPage, TaskQuery, TaskResponse, TaskStatusRequest, TaskWriteRequest } from './api.models';

@Injectable({ providedIn: 'root' })
export class TaskApiService {
  private readonly http = inject(HttpClient);
  private readonly apiBaseUrl = inject(API_BASE_URL);
  readonly revision = signal(0);

  listTasks(query: TaskQuery): Observable<TaskPage> {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(query)) {
      if (value !== undefined && value !== null && value !== '') {
        params = params.set(key, value);
      }
    }
    return this.http.get<TaskPage>(`${this.apiBaseUrl}/api/v1/tasks`, { params });
  }

  getTask(id: string): Observable<TaskResponse> {
    return this.http.get<TaskResponse>(`${this.apiBaseUrl}/api/v1/tasks/${encodeURIComponent(id)}`);
  }

  createTask(request: TaskWriteRequest): Observable<HttpResponse<TaskResponse>> {
    return this.http.post<TaskResponse>(`${this.apiBaseUrl}/api/v1/tasks`, request, { observe: 'response' }).pipe(
      tap(() => this.markChanged()),
    );
  }

  updateTask(id: string, version: number, request: TaskWriteRequest): Observable<HttpResponse<TaskResponse>> {
    return this.http.put<TaskResponse>(`${this.apiBaseUrl}/api/v1/tasks/${encodeURIComponent(id)}`, request, {
      headers: this.ifMatch(version),
      observe: 'response',
    }).pipe(tap(() => this.markChanged()));
  }

  assignTask(id: string, version: number, assigneeId: string | null): Observable<HttpResponse<TaskResponse>> {
    const request: TaskAssigneeRequest = { assigneeId };
    return this.http.patch<TaskResponse>(`${this.apiBaseUrl}/api/v1/tasks/${encodeURIComponent(id)}/assignee`, request, {
      headers: this.ifMatch(version),
      observe: 'response',
    }).pipe(tap(() => this.markChanged()));
  }

  changeStatus(id: string, version: number, status: TaskStatusRequest['status']): Observable<HttpResponse<TaskResponse>> {
    const request: TaskStatusRequest = { status };
    return this.http.patch<TaskResponse>(`${this.apiBaseUrl}/api/v1/tasks/${encodeURIComponent(id)}/status`, request, {
      headers: this.ifMatch(version),
      observe: 'response',
    }).pipe(tap(() => this.markChanged()));
  }

  deleteTask(id: string, version: number): Observable<HttpResponse<void>> {
    return this.http.delete<void>(`${this.apiBaseUrl}/api/v1/tasks/${encodeURIComponent(id)}`, {
      headers: this.ifMatch(version),
      observe: 'response',
    }).pipe(tap(() => this.markChanged()));
  }

  private ifMatch(version: number): HttpHeaders {
    return new HttpHeaders({ 'If-Match': `"${version}"` });
  }

  private markChanged(): void {
    this.revision.update((value) => value + 1);
  }
}
