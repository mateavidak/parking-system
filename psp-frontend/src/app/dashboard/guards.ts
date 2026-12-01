import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { TokenScope, TokenStorage, UserRole } from '../core/token-storage';

/**
 * Guards read the decoded token payload without verifying it; the backend checks role and scope
 * on every request.
 */
export function scopeGuard(scope: TokenScope): CanActivateFn {
  return () => {
    const payload = inject(TokenStorage).payload();
    return payload?.scope === scope ? true : inject(Router).createUrlTree(['/dashboard/login']);
  };
}

export function roleGuard(role: UserRole): CanActivateFn {
  return () => {
    const payload = inject(TokenStorage).payload();
    if (payload?.scope === 'FULL' && payload.role === role) {
      return true;
    }
    const router = inject(Router);
    if (payload?.scope === 'FULL') {
      // Logged in with another role: open that role's dashboard.
      return router.createUrlTree([
        payload.role === 'SUPER_ADMIN' ? '/dashboard/admin/merchants' : '/dashboard/merchant/settings',
      ]);
    }
    return router.createUrlTree(['/dashboard/login']);
  };
}

/** /dashboard opens the dashboard of the role, or the login page. */
export const homeGuard: CanActivateFn = () => {
  const payload = inject(TokenStorage).payload();
  const router = inject(Router);
  if (payload?.scope !== 'FULL') {
    return router.createUrlTree(['/dashboard/login']);
  }
  return router.createUrlTree([
    payload.role === 'SUPER_ADMIN' ? '/dashboard/admin/merchants' : '/dashboard/merchant/settings',
  ]);
};
