import { TaskResponse, TaskStatus, UserProfile } from './api.models';

/** UI affordances only; backend service authorization remains authoritative. */
export function canManageTask(task: TaskResponse, profile: UserProfile | null): boolean {
  return !!profile && (profile.role === 'ADMIN' || profile.id === task.createdBy || profile.id === task.assignedTo);
}

export function canAssignTask(task: TaskResponse, profile: UserProfile | null): boolean {
  return !!profile && (profile.role === 'ADMIN' || profile.id === task.createdBy);
}

export function canEditTask(task: TaskResponse, profile: UserProfile | null): boolean {
  return task.status !== 'COMPLETED' && canManageTask(task, profile);
}

export function canDeleteTask(task: TaskResponse, profile: UserProfile | null): boolean {
  return task.status !== 'COMPLETED' && !!profile
    && (profile.role === 'ADMIN' || (task.status === 'PENDING' && profile.id === task.createdBy));
}

export function canChangeTaskStatus(task: TaskResponse, profile: UserProfile | null): boolean {
  return task.status !== 'COMPLETED' && !!profile
    && (profile.role === 'ADMIN' || task.assignedTo === profile.id);
}

export function nextTaskStatus(task: TaskResponse, profile: UserProfile | null): TaskStatus | null {
  if (!canChangeTaskStatus(task, profile)) return null;
  if (task.status === 'PENDING') return task.assignedTo ? 'IN_PROGRESS' : null;
  if (task.status === 'IN_PROGRESS') return 'COMPLETED';
  return null;
}
