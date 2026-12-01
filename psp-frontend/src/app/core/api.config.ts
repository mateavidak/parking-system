import { environment } from '../../environments/environment';

export const API_BASE_URL = environment.apiBaseUrl;

/** API prefixes that get the Bearer token from the auth interceptor. */
export const DASHBOARD_API_PREFIXES = ['/admin', '/merchant', '/auth'].map((p) => API_BASE_URL + p);

/** Login steps show their own 401 errors (wrong password or code) instead of a forced logout. */
export const AUTH_STEP_URLS = ['/auth/login', '/auth/password', '/auth/mfa/'].map(
  (p) => API_BASE_URL + p,
);

export function isDashboardApi(url: string): boolean {
  return DASHBOARD_API_PREFIXES.some((prefix) => url.startsWith(prefix));
}

export function isAuthStep(url: string): boolean {
  return AUTH_STEP_URLS.some((prefix) => url.startsWith(prefix));
}
