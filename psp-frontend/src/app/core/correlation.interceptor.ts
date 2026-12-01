import { HttpInterceptorFn } from '@angular/common/http';
import { API_BASE_URL } from './api.config';

/** Adds X-Correlation-Id to PSP backend requests (same id appears in backend logs and audit log). */
export const correlationInterceptor: HttpInterceptorFn = (req, next) => {
  if (!req.url.startsWith(API_BASE_URL) || req.headers.has('X-Correlation-Id')) {
    return next(req);
  }
  return next(req.clone({ setHeaders: { 'X-Correlation-Id': crypto.randomUUID() } }));
};
