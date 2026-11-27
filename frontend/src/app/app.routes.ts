import { Routes } from '@angular/router';
import { authenticatedGuard } from './core/auth.guard';
import { adminGuard } from './core/admin.guard';
import { passwordChangeGuard } from './core/password-change.guard';

export const routes: Routes = [
  {
    path: 'login',
    loadComponent: () => import('./pages/login/login-page').then((module) => module.LoginPage),
  },
  {
    path: 'app',
    canActivate: [authenticatedGuard],
    canActivateChild: [passwordChangeGuard],
    loadComponent: () => import('./layout/app-shell/app-shell').then((module) => module.AppShell),
    children: [
      {
        path: 'dashboard',
        loadComponent: () => import('./pages/dashboard/dashboard-page').then((module) => module.DashboardPage),
      },
      {
        path: 'tasks/new',
        loadComponent: () => import('./pages/tasks/create-task-page').then((module) => module.CreateTaskPage),
      },
      {
        path: 'password-change',
        loadComponent: () => import('./pages/password-change/password-change-page').then((module) => module.PasswordChangePage),
      },
      {
        path: 'tasks/:id',
        loadComponent: () => import('./pages/tasks/task-detail-page').then((module) => module.TaskDetailPage),
      },
      {
        path: 'tasks',
        loadComponent: () => import('./pages/tasks/tasks-page').then((module) => module.TasksPage),
      },
      {
        path: 'employees',
        canActivate: [adminGuard],
        loadComponent: () => import('./pages/employees/employees-page').then((module) => module.EmployeesPage),
      },
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
    ],
  },
  { path: '', pathMatch: 'full', redirectTo: 'app/dashboard' },
  { path: '**', redirectTo: 'app/dashboard' },
];
