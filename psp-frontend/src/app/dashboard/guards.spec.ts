import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Router, RouterStateSnapshot, UrlTree, provideRouter } from '@angular/router';
import { TOKEN_KEY } from '../core/token-storage';
import { roleGuard, scopeGuard } from './guards';

function fakeToken(payload: object): string {
  const encode = (value: object) =>
    btoa(JSON.stringify(value)).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_');
  return `${encode({ alg: 'HS256' })}.${encode(payload)}.signature`;
}

function run(guard: ReturnType<typeof roleGuard>): boolean | UrlTree {
  return TestBed.runInInjectionContext(() =>
    guard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
  ) as boolean | UrlTree;
}

describe('dashboard guards', () => {
  const inFuture = Math.floor(Date.now() / 1000) + 600;

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({ providers: [provideRouter([])] });
  });

  it('redirects to login when there is no token', () => {
    const result = run(roleGuard('SUPER_ADMIN'));
    const router = TestBed.inject(Router);
    expect(result instanceof UrlTree).toBe(true);
    expect(router.serializeUrl(result as UrlTree)).toBe('/dashboard/login');
  });

  it('redirects to login when the token expired', () => {
    sessionStorage.setItem(TOKEN_KEY, fakeToken({ role: 'SUPER_ADMIN', scope: 'FULL', exp: 1 }));
    const result = run(roleGuard('SUPER_ADMIN'));
    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/dashboard/login');
  });

  it('allows the matching role with FULL scope', () => {
    sessionStorage.setItem(TOKEN_KEY, fakeToken({ role: 'SUPER_ADMIN', scope: 'FULL', exp: inFuture }));
    expect(run(roleGuard('SUPER_ADMIN'))).toBe(true);
  });

  it('sends another role to its own dashboard', () => {
    sessionStorage.setItem(
      TOKEN_KEY,
      fakeToken({ role: 'MERCHANT_ADMIN', scope: 'FULL', merchantId: 'm', exp: inFuture }),
    );
    const result = run(roleGuard('SUPER_ADMIN'));
    expect(TestBed.inject(Router).serializeUrl(result as UrlTree)).toBe('/dashboard/merchant/settings');
  });

  it('a step token only opens its own step', () => {
    sessionStorage.setItem(
      TOKEN_KEY,
      fakeToken({ role: 'SUPER_ADMIN', scope: 'PASSWORD_CHANGE', exp: inFuture }),
    );
    expect(run(scopeGuard('PASSWORD_CHANGE'))).toBe(true);
    expect(run(scopeGuard('MFA_SETUP')) instanceof UrlTree).toBe(true);
    expect(run(roleGuard('SUPER_ADMIN')) instanceof UrlTree).toBe(true);
  });
});
