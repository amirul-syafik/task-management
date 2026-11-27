import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { API_BASE_URL } from './api-config';
import { TaskResponse, TaskWriteRequest } from './api.models';
import { TaskApiService } from './task-api.service';

const TASK_ID = 'ae6ae5a7-17d6-4e5f-bc76-dbc21e9dd1ae';
const USER_ID = 'c2c1b9e8-74ce-4204-a39d-f30be7a93c4b';

const task: TaskResponse = {
  id: TASK_ID,
  title: 'Write integration notes',
  description: null,
  status: 'PENDING',
  priority: 'MEDIUM',
  createdBy: USER_ID,
  createdByUsername: 'owner',
  assignedTo: null,
  assignedToUsername: null,
  dueDate: null,
  createdAt: '2031-04-05T09:30:00Z',
  updatedAt: '2031-04-05T09:30:00Z',
  version: 4,
};

const writeRequest: TaskWriteRequest = {
  title: task.title,
  description: task.description,
  priority: task.priority,
  dueDate: task.dueDate,
};

describe('TaskApiService', () => {
  let api: TaskApiService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: API_BASE_URL, useValue: 'http://localhost:8080' },
      ],
    });
    api = TestBed.inject(TaskApiService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('creates a task with only the writable request fields', () => {
    api.createTask(writeRequest).subscribe((response) => expect(response.body).toEqual(task));
    const request = http.expectOne('http://localhost:8080/api/v1/tasks');
    expect(request.request.method).toBe('POST');
    expect(request.request.body).toEqual(writeRequest);
    request.flush(task, { status: 201, statusText: 'Created' });
    expect(api.revision()).toBe(1);
  });

  it('updates using the API task version as a quoted If-Match value', () => {
    api.updateTask(TASK_ID, 4, writeRequest).subscribe((response) => expect(response.body).toEqual(task));
    const request = http.expectOne(`http://localhost:8080/api/v1/tasks/${TASK_ID}`);
    expect(request.request.method).toBe('PUT');
    expect(request.request.headers.get('If-Match')).toBe('"4"');
    request.flush(task);
  });

  it('assigns an existing-user UUID and sends If-Match', () => {
    api.assignTask(TASK_ID, 4, USER_ID).subscribe();
    const request = http.expectOne(`http://localhost:8080/api/v1/tasks/${TASK_ID}/assignee`);
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ assigneeId: USER_ID });
    expect(request.request.headers.get('If-Match')).toBe('"4"');
    request.flush(task);
  });

  it('unassigns with an explicit null assignee and sends If-Match', () => {
    api.assignTask(TASK_ID, 4, null).subscribe();
    const request = http.expectOne(`http://localhost:8080/api/v1/tasks/${TASK_ID}/assignee`);
    expect(request.request.body).toEqual({ assigneeId: null });
    expect(request.request.headers.get('If-Match')).toBe('"4"');
    request.flush(task);
  });

  it('sends the requested status transition with If-Match', () => {
    api.changeStatus(TASK_ID, 4, 'IN_PROGRESS').subscribe();
    const request = http.expectOne(`http://localhost:8080/api/v1/tasks/${TASK_ID}/status`);
    expect(request.request.method).toBe('PATCH');
    expect(request.request.body).toEqual({ status: 'IN_PROGRESS' });
    expect(request.request.headers.get('If-Match')).toBe('"4"');
    request.flush({ ...task, status: 'IN_PROGRESS', version: 5 });
  });

  it('deletes with If-Match and expects the no-content response', () => {
    api.deleteTask(TASK_ID, 4).subscribe((response) => expect(response.status).toBe(204));
    const request = http.expectOne(`http://localhost:8080/api/v1/tasks/${TASK_ID}`);
    expect(request.request.method).toBe('DELETE');
    expect(request.request.headers.get('If-Match')).toBe('"4"');
    request.flush(null, { status: 204, statusText: 'No Content' });
  });
});
