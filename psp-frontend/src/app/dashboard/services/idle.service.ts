import { Injectable, NgZone, OnDestroy, inject } from '@angular/core';
import { NavigationEnd, Router } from '@angular/router';
import { Subscription, filter, finalize } from 'rxjs';
import { TokenStorage } from '../../core/token-storage';
import { AuthApi } from './auth-api';

const ACTIVITY_EVENTS = ['mousedown', 'keydown', 'scroll', 'touchstart'];
/** The token is refreshed when less than this is left until it expires (and the user is active). */
export const REFRESH_BEFORE_EXPIRY_MS = 2 * 60_000;
export const CHECK_INTERVAL_MS = 15_000;

/**
 * Inactivity logout (PCI DSS 8.2.8): after idleTimeoutMinutes without activity the user is logged
 * out. While the user is active, the short-lived access token is refreshed before it expires.
 */
@Injectable({ providedIn: 'root' })
export class IdleService implements OnDestroy {
  private readonly auth = inject(AuthApi);
  private readonly tokens = inject(TokenStorage);
  private readonly router = inject(Router);
  private readonly zone = inject(NgZone);
  private idleMs = 0;
  private lastActivity = 0;
  private refreshing = false;
  private timer?: ReturnType<typeof setInterval>;
  private navigation?: Subscription;
  private readonly markActive = () => {
    this.lastActivity = Date.now();
  };

  start(idleTimeoutMinutes: number): void {
    this.stop();
    this.idleMs = idleTimeoutMinutes * 60_000;
    this.lastActivity = Date.now();
    this.zone.runOutsideAngular(() => {
      ACTIVITY_EVENTS.forEach((event) =>
        window.addEventListener(event, this.markActive, { passive: true, capture: true }),
      );
      this.timer = setInterval(() => this.check(), CHECK_INTERVAL_MS);
    });
    this.navigation = this.router.events
      .pipe(filter((event) => event instanceof NavigationEnd))
      .subscribe(this.markActive);
  }

  stop(): void {
    clearInterval(this.timer);
    this.timer = undefined;
    this.navigation?.unsubscribe();
    this.navigation = undefined;
    ACTIVITY_EVENTS.forEach((event) =>
      window.removeEventListener(event, this.markActive, { capture: true }),
    );
  }

  ngOnDestroy(): void {
    this.stop();
  }

  private check(): void {
    const now = Date.now();
    if (now - this.lastActivity >= this.idleMs) {
      this.zone.run(() => {
        this.stop();
        this.auth.logout('idle');
      });
      return;
    }
    const payload = this.tokens.payload();
    if (!payload) {
      this.zone.run(() => {
        this.stop();
        this.auth.logout('expired');
      });
      return;
    }
    if (!this.refreshing && payload.exp * 1000 - now < REFRESH_BEFORE_EXPIRY_MS) {
      this.refreshing = true;
      this.zone.run(() =>
        this.auth
          .refresh()
          .pipe(finalize(() => (this.refreshing = false)))
          // A 401 is handled by the auth interceptor (back to login).
          .subscribe({ error: () => undefined }),
      );
    }
  }
}
