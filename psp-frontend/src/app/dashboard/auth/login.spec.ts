import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { TOKEN_KEY } from '../../core/token-storage';
import { AuthApi } from '../services/auth-api';
import { Login } from './login';

describe('Login', () => {
  let authApi: AuthApi;
  let router: Router;

  beforeEach(async () => {
    sessionStorage.clear();
    await TestBed.configureTestingModule({
      imports: [Login],
      providers: [provideRouter([]), provideHttpClient()],
    }).compileComponents();
    authApi = TestBed.inject(AuthApi);
    router = TestBed.inject(Router);
  });

  function submit(username: string, password: string): HTMLElement {
    const fixture = TestBed.createComponent(Login);
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;
    const user = element.querySelector<HTMLInputElement>('#username')!;
    const pass = element.querySelector<HTMLInputElement>('#password')!;
    user.value = username;
    user.dispatchEvent(new Event('input'));
    pass.value = password;
    pass.dispatchEvent(new Event('input'));
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
    return element;
  }

  it('goes to change-password when the backend asks for PASSWORD_CHANGE', () => {
    const navigate = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    const login = vi
      .spyOn(authApi, 'login')
      .mockReturnValue(of({ step: 'PASSWORD_CHANGE', token: 'step-token' }));

    submit('parking-admin', 'ParkingAdmin#2026');

    expect(login).toHaveBeenCalledWith('parking-admin', 'ParkingAdmin#2026');
    expect(sessionStorage.getItem(TOKEN_KEY)).toBe('step-token');
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull();
    expect(navigate).toHaveBeenCalledWith('/dashboard/change-password');
  });

  it('goes to mfa-verify for MFA_VERIFY', () => {
    const navigate = vi.spyOn(router, 'navigateByUrl').mockResolvedValue(true);
    vi.spyOn(authApi, 'login').mockReturnValue(of({ step: 'MFA_VERIFY', token: 't' }));
    submit('superadmin', 'Lozinka#2026x');
    expect(navigate).toHaveBeenCalledWith('/dashboard/mfa-verify');
  });

  it('shows the backend error message', () => {
    vi.spyOn(authApi, 'login').mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 401,
            error: { status: 401, detail: 'Pogrešno korisničko ime ili lozinka' },
          }),
      ),
    );
    const element = submit('x', 'y');
    expect(element.textContent).toContain('Pogrešno korisničko ime ili lozinka');
  });

  it('does not call the backend when fields are empty', () => {
    const login = vi.spyOn(authApi, 'login');
    submit('', '');
    expect(login).not.toHaveBeenCalled();
  });
});
