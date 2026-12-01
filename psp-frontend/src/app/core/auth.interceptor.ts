import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { catchError, throwError } from 'rxjs';
import { isAuthStep, isDashboardApi } from './api.config';
import { TokenStorage } from './token-storage';

/**
 * Adds Authorization: Bearer ONLY to apiBaseUrl/admin, /merchant and /auth requests. A 401 from the
 * dashboard API clears the token and opens the login page, except for login steps.
 */
export const authInterceptor: HttpInterceptorFn = (req, next) => {
  if (!isDashboardApi(req.url)) {
    return next(req);
  }
  const tokens = inject(TokenStorage);
  const router = inject(Router);
  const token = tokens.get();
  const request = token ? req.clone({ setHeaders: { Authorization: `Bearer ${token}` } }) : req;
  return next(request).pipe(
    catchError((error: unknown) => {
      if (error instanceof HttpErrorResponse && error.status === 401 && !isAuthStep(req.url)) {
        tokens.clear();
        router.navigate(['/dashboard/login'], { queryParams: { reason: 'expired' } });
      }
      return throwError(() => error);
    }),
  );
};
