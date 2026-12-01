import { provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { NEVER, of } from 'rxjs';
import { TOKEN_KEY } from '../../core/token-storage';
import { AuthApi } from './auth-api';
import { CHECK_INTERVAL_MS, IdleService } from './idle.service';

function fakeToken(expiresInSeconds: number): string {
  const encode = (value: object) =>
    btoa(JSON.stringify(value)).replace(/=+$/, '').replace(/\+/g, '-').replace(/\//g, '_');
  const exp = Math.floor(Date.now() / 1000) + expiresInSeconds;
  return `${encode({ alg: 'HS256' })}.${encode({ role: 'SUPER_ADMIN', scope: 'FULL', exp })}.sig`;
}

describe('IdleService', () => {
  let service: IdleService;
  let auth: AuthApi;

  beforeEach(() => {
    vi.useFakeTimers();
    sessionStorage.clear();
    TestBed.configureTestingModule({ providers: [provideRouter([]), provideHttpClient()] });
    service = TestBed.inject(IdleService);
    auth = TestBed.inject(AuthApi);
  });

  afterEach(() => {
    service.stop();
    vi.useRealTimers();
  });

  it('refreshes the token when the user is active and the token is about to expire', () => {
    const refresh = vi.spyOn(auth, 'refresh').mockReturnValue(of(undefined));
    const logout = vi.spyOn(auth, 'logout').mockImplementation(() => undefined);
    sessionStorage.setItem(TOKEN_KEY, fakeToken(60));
    service.start(15);

    window.dispatchEvent(new Event('keydown'));
    vi.advanceTimersByTime(CHECK_INTERVAL_MS);

    expect(refresh).toHaveBeenCalledTimes(1);
    expect(logout).not.toHaveBeenCalled();
  });

  it('runs only one refresh at a time', () => {
    const refresh = vi.spyOn(auth, 'refresh').mockReturnValue(NEVER);
    sessionStorage.setItem(TOKEN_KEY, fakeToken(100));
    service.start(15);

    window.dispatchEvent(new Event('mousedown'));
    vi.advanceTimersByTime(CHECK_INTERVAL_MS * 3);

    expect(refresh).toHaveBeenCalledTimes(1);
  });

  it('does not refresh while there is enough time left', () => {
    const refresh = vi.spyOn(auth, 'refresh').mockReturnValue(of(undefined));
    sessionStorage.setItem(TOKEN_KEY, fakeToken(14 * 60));
    service.start(15);

    vi.advanceTimersByTime(CHECK_INTERVAL_MS);

    expect(refresh).not.toHaveBeenCalled();
  });

  it('logs out after the idle timeout without activity', () => {
    const refresh = vi.spyOn(auth, 'refresh').mockReturnValue(of(undefined));
    const logout = vi.spyOn(auth, 'logout').mockImplementation(() => undefined);
    sessionStorage.setItem(TOKEN_KEY, fakeToken(60 * 60));
    service.start(15);

    vi.advanceTimersByTime(15 * 60_000);

    expect(logout).toHaveBeenCalledWith('idle');
    expect(refresh).not.toHaveBeenCalled();
  });
});
