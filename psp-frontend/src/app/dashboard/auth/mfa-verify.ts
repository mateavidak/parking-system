import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { problemMessages } from '../../core/problem';
import { AuthApi } from '../services/auth-api';
import { ErrorAlert } from '../shared/error-alert';
import { SIX_DIGITS } from '../shared/validators';

@Component({
  selector: 'app-mfa-verify',
  imports: [ReactiveFormsModule, ErrorAlert, RouterLink],
  template: `
    <main class="center-page">
      <section class="card narrow">
        <div class="brand">PSP · Dashboard</div>
        <h1>Verifikacija</h1>
        <p class="muted">Unesite kod iz aplikacije Authenticator.</p>
        <app-error-alert [messages]="errors()" />
        <form [formGroup]="form" (ngSubmit)="verify()" novalidate>
          <div class="field">
            <label for="code">Verifikacioni kod</label>
            <input id="code" class="code-input" formControlName="code" inputmode="numeric"
                   autocomplete="one-time-code" maxlength="6" placeholder="000000" />
            @if (form.controls.code.touched && form.controls.code.invalid) {
              <span class="error">Kod ima 6 cifara.</span>
            }
          </div>
          <button class="btn btn-primary btn-block" type="submit" [disabled]="loading()">Potvrdi</button>
        </form>
        <p class="text-center small"><a routerLink="/dashboard/login">Nazad na prijavu</a></p>
      </section>
    </main>
  `,
})
export class MfaVerify {
  private readonly auth = inject(AuthApi);
  protected readonly loading = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    code: ['', [Validators.required, Validators.pattern(SIX_DIGITS)]],
  });

  verify(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.errors.set([]);
    this.auth.verifyMfa(this.form.getRawValue().code).subscribe({
      next: (response) => {
        this.loading.set(false);
        this.auth.continueWith(response);
      },
      error: (error) => {
        this.loading.set(false);
        this.form.reset();
        this.errors.set(problemMessages(error));
      },
    });
  }
}
