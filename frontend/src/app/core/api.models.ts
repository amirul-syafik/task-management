export type UserRole = 'ADMIN' | 'USER';
export type TaskStatus = 'PENDING' | 'IN_PROGRESS' | 'COMPLETED';
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH';

export interface LoginRequest {
  username: string;
  password: string;
}

export interface ChangePasswordRequest {
  currentPassword: string;
  newPassword: string;
}

export interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
}

export interface UserProfile {
  id: string;
  username: string;
  role: UserRole;
  passwordChangeRequired: boolean;
}

export interface UserResponse {
  id: string;
  username: string;
  role: UserRole;
}

export interface AssignableUser {
  id: string;
  username: string;
}

export interface AssignableUserPage {
  content: AssignableUser[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export interface UserPage {
  content: UserResponse[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export interface UserCreateRequest {
  username: string;
  password: string;
  role?: UserRole;
}

export interface TaskResponse {
  id: string;
  title: string;
  description: string | null;
  status: TaskStatus;
  priority: TaskPriority;
  createdBy: string;
  createdByUsername: string;
  assignedTo: string | null;
  assignedToUsername: string | null;
  dueDate: string | null;
  createdAt: string;
  updatedAt: string;
  version: number;
}

export interface TaskPage {
  content: TaskResponse[];
  totalElements: number;
  totalPages: number;
  number: number;
  size: number;
  first: boolean;
  last: boolean;
}

export interface TaskQuery {
  page?: number;
  size?: number;
  sort?: string;
  status?: TaskStatus;
  priority?: TaskPriority;
  dueDateFrom?: string;
  dueDateTo?: string;
}

export interface TaskWriteRequest {
  title: string;
  description: string | null;
  priority: TaskPriority;
  dueDate: string | null;
}

export interface TaskAssigneeRequest {
  assigneeId: string | null;
}

export interface TaskStatusRequest {
  status: TaskStatus;
}

export interface ProblemDetail {
  type?: string;
  title?: string;
  status?: number;
  detail?: string;
  code?: string;
  invalidFields?: string[];
}
