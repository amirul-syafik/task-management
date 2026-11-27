import { Component, OnInit, input, output } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { TaskPriority, TaskWriteRequest } from '../../core/api.models';

export interface TaskEditorValue {
  title: string;
  description: string | null;
  priority: TaskPriority;
  dueDate: string | null;
}

@Component({
  selector: 'app-task-editor',
  imports: [ReactiveFormsModule],
  templateUrl: './task-editor.html',
  styleUrl: './task-editor.scss',
})
export class TaskEditor implements OnInit {
  readonly initialValue = input<TaskEditorValue | null>(null);
  readonly saveLabel = input('Save task');
  readonly isSaving = input(false);
  readonly serverError = input('');
  readonly invalidFields = input<string[]>([]);
  readonly save = output<TaskWriteRequest>();
  readonly cancel = output<void>();

  readonly form = new FormGroup({
    title: new FormControl('', { nonNullable: true, validators: [Validators.required, Validators.pattern(/\S/), Validators.maxLength(200)] }),
    description: new FormControl('', { nonNullable: true, validators: [Validators.maxLength(10_000)] }),
    priority: new FormControl<TaskPriority | ''>('', { nonNullable: true, validators: [Validators.required] }),
    dueDate: new FormControl('', { nonNullable: true }),
  });

  ngOnInit(): void {
    const initial = this.initialValue();
    if (!initial) return;
    this.form.setValue({
      title: initial.title,
      description: initial.description ?? '',
      priority: initial.priority,
      dueDate: this.toLocalDateTime(initial.dueDate),
    });
  }

  submit(): void {
    this.form.markAllAsTouched();
    if (this.form.invalid || this.isSaving()) return;

    const value = this.form.getRawValue();
    const dueDate = value.dueDate ? new Date(value.dueDate).toISOString() : null;
    this.save.emit({
      title: value.title.trim(),
      description: value.description.trim() ? value.description : null,
      priority: value.priority as TaskPriority,
      dueDate,
    });
  }

  hasServerError(field: string): boolean {
    return this.invalidFields().includes(field);
  }

  private toLocalDateTime(value: string | null): string {
    if (!value) return '';
    const date = new Date(value);
    if (Number.isNaN(date.getTime())) return '';
    const localDate = new Date(date.getTime() - date.getTimezoneOffset() * 60_000);
    return localDate.toISOString().slice(0, 16);
  }
}
