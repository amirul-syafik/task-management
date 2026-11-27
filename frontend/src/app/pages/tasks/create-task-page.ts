import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { ProblemDetail, TaskWriteRequest } from '../../core/api.models';
import { TaskApiService } from '../../core/task-api.service';
import { TaskEditor } from '../../shared/task-editor/task-editor';

@Component({
  selector: 'app-create-task-page',
  imports: [RouterLink, TaskEditor],
  templateUrl: './create-task-page.html',
  styleUrl: './create-task-page.scss',
})
export class CreateTaskPage {
  private readonly taskApi = inject(TaskApiService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  readonly isSaving = signal(false);
  readonly errorMessage = signal('');
  readonly invalidFields = signal<string[]>([]);

  createTask(request: TaskWriteRequest): void {
    if (this.isSaving()) return;
    this.isSaving.set(true);
    this.errorMessage.set('');
    this.invalidFields.set([]);
    this.taskApi.createTask(request).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (response) => {
        this.isSaving.set(false);
        if (!response.body) {
          this.errorMessage.set('The API did not return the created task. Refresh the task list before retrying.');
          return;
        }
        void this.router.navigate(['/app/tasks'], { queryParams: { createdTask: response.body.id } });
      },
      error: (error: unknown) => {
        this.isSaving.set(false);
        this.setError(error);
      },
    });
  }

  goBack(): void {
    void this.router.navigateByUrl('/app/tasks');
  }

  private setError(error: unknown): void {
    if (!(error instanceof HttpErrorResponse)) {
      this.errorMessage.set('The task could not be created. Please try again.');
      return;
    }
    if (error.status === 0) {
      this.errorMessage.set('The task service could not be reached. Check the API connection and try again.');
      return;
    }
    const problem = error.error as ProblemDetail | null;
    if (error.status === 400) {
      this.invalidFields.set(problem?.invalidFields ?? []);
      this.errorMessage.set('The API rejected the task details. Review the fields and try again.');
    } else if (error.status === 413) {
      this.errorMessage.set('The request is larger than the API’s 1 MiB limit. Shorten the description and try again.');
    } else if (error.status === 403) {
      this.errorMessage.set('Your account is not permitted to create tasks.');
    } else {
      this.errorMessage.set('The task could not be created. Please try again.');
    }
  }
}
