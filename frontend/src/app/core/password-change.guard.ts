import { inject } from '@angular/core';
import { CanActivateChildFn, Router } from '@angular/router';
import { catchError, map, of } from 'rxjs';
import { AuthService } from './auth.service';

const passwordChangePath = '/app/password-change';

export const passwordChangeGuard: CanActivateChildFn = (_route, state) => {
  const auth = inject(AuthService);
  const router = inject(Router);
  return auth.currentUser().pipe(
    map((profile) => profile.passwordChangeRequired && state.url.split('?')[0] !== passwordChangePath
      ? router.createUrlTree([passwordChangePath])
      : true),
    catchError(() => of(router.createUrlTree(['/login']))),
  );
};
