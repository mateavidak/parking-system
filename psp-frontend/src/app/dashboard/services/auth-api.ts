import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Router } from '@angular/router';
import { Observable, catchError, finalize, map, of } from 'rxjs';
import { API_BASE_URL } from '../../core/api.config';
import { TokenStorage } from '../../core/token-storage';
import { LoginStepResponse, Me, MfaSetupResponse, RefreshResponse } from '../models';

const ROUTE_BY_STEP: Record<string, string> = {
  PASSWORD_CHANGE: '/dashboard/change-password',
  MFA_SETUP: '/dashboard/mfa-setup',
  MFA_VERIFY: '/dashboard/mfa-verify',
};

/** Dashboard login steps; the token of the current step is kept in sessionStorage. */
@Injectable({ providedIn: 'root' })
export class AuthApi {
  private readonly http = inject(HttpClient);
  private readonly tokens = inject(TokenStorage);
  private readonly router = inject(Router);
  private readonly base = `${API_BASE_URL}/auth`;

  login(username: string, password: string): Observable<LoginStepResponse> {
    return this.http.post<LoginStepResponse>(`${this.base}/login`, { username, password });
  }

  changePassword(currentPassword: string, newPassword: string): Observable<LoginStepResponse> {
    return this.http.post<LoginStepResponse>(`${this.base}/password`, {
      currentPassword,
      newPassword,
    });
  }

  setupMfa(): Observable<MfaSetupResponse> {
    return this.http.post<MfaSetupResponse>(`${this.base}/mfa/setup`, {});
  }

  confirmMfa(code: string): Observable<LoginStepResponse> {
    return this.http.post<LoginStepResponse>(`${this.base}/mfa/confirm`, { code });
  }

  verifyMfa(code: string): Observable<LoginStepResponse> {
    return this.http.post<LoginStepResponse>(`${this.base}/mfa/verify`, { code });
  }

  me(): Observable<Me> {
    return this.http.get<Me>(`${this.base}/me`);
  }

  /** New FULL token for an active user; other tabs keep their tokens. */
  refresh(): Observable<void> {
    return this.http.post<RefreshResponse>(`${this.base}/refresh`, {}).pipe(
      map((response) => this.tokens.set(response.accessToken)),
    );
  }

  /** Stores the token from the response and opens the next step (or the dashboard of the role). */
  continueWith(response: LoginStepResponse): Promise<boolean> {
    if (response.step === 'DONE' && response.accessToken) {
      this.tokens.set(response.accessToken);
      return this.router.navigateByUrl(this.homeUrl());
    }
    if (response.token) {
      this.tokens.set(response.token);
    }
    return this.router.navigateByUrl(ROUTE_BY_STEP[response.step] ?? '/dashboard/login');
  }

  homeUrl(): string {
    const payload = this.tokens.payload();
    if (payload?.scope !== 'FULL') {
      return '/dashboard/login';
    }
    return payload.role === 'SUPER_ADMIN' ? '/dashboard/admin/merchants' : '/dashboard/merchant/settings';
  }

  /** Calls /auth/logout (revokes all tokens of the user) and clears the stored token. */
  logout(reason?: 'idle' | 'logout' | 'expired'): void {
    const finish = () => {
      this.tokens.clear();
      this.router.navigate(['/dashboard/login'], reason ? { queryParams: { reason } } : {});
    };
    if (this.tokens.payload()?.scope !== 'FULL') {
      finish();
      return;
    }
    this.http
      .post<void>(`${this.base}/logout`, {})
      .pipe(
        catchError(() => of(undefined)),
        finalize(finish),
      )
      .subscribe();
  }
}
