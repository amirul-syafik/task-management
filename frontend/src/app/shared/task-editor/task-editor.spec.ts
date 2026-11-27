import { TestBed } from '@angular/core/testing';
import { TaskEditor, TaskEditorValue } from './task-editor';

describe('TaskEditor', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({ imports: [TaskEditor] }).compileComponents();
  });

  it('requires a nonblank title and a priority', () => {
    const fixture = TestBed.createComponent(TaskEditor);
    fixture.detectChanges();
    const editor = fixture.componentInstance;

    editor.form.controls.title.setValue('   ');
    editor.form.controls.priority.setValue('');
    editor.submit();

    expect(editor.form.controls.title.invalid).toBe(true);
    expect(editor.form.controls.priority.invalid).toBe(true);
  });

  it('enforces the backend title and description limits', () => {
    const fixture = TestBed.createComponent(TaskEditor);
    fixture.detectChanges();
    const editor = fixture.componentInstance;

    editor.form.controls.title.setValue('x'.repeat(201));
    editor.form.controls.description.setValue('x'.repeat(10_001));
    editor.form.controls.priority.setValue('HIGH');
    editor.submit();

    expect(editor.form.controls.title.invalid).toBe(true);
    expect(editor.form.controls.description.invalid).toBe(true);
  });

  it('emits only writable fields and converts local due time to an ISO instant', () => {
    const fixture = TestBed.createComponent(TaskEditor);
    fixture.detectChanges();
    const editor = fixture.componentInstance;
    const localDateTime = '2031-04-05T09:30';
    let submitted: unknown;
    editor.save.subscribe((request) => submitted = request);
    editor.form.setValue({
      title: '  Review migration plan  ',
      description: '  Include rollback notes  ',
      priority: 'HIGH',
      dueDate: localDateTime,
    });

    editor.submit();

    expect(submitted).toEqual({
      title: 'Review migration plan',
      description: '  Include rollback notes  ',
      priority: 'HIGH',
      dueDate: new Date(localDateTime).toISOString(),
    });
  });

  it('uses the task data provided by the API when editing', () => {
    const fixture = TestBed.createComponent(TaskEditor);
    const initial: TaskEditorValue = {
      title: 'Update documentation',
      description: 'API-sourced description',
      priority: 'MEDIUM',
      dueDate: '2031-04-05T09:30:00.000Z',
    };
    fixture.componentRef.setInput('initialValue', initial);
    fixture.detectChanges();

    expect(fixture.componentInstance.form.controls.title.value).toBe(initial.title);
    expect(fixture.componentInstance.form.controls.description.value).toBe(initial.description);
    expect(fixture.componentInstance.form.controls.priority.value).toBe(initial.priority);
    expect(new Date(fixture.componentInstance.form.controls.dueDate.value).toISOString()).toBe(initial.dueDate);
  });
});
