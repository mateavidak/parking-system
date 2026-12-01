import { Component, inject, input, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { TokenStorage } from '../../core/token-storage';
import { problemMessages } from '../../core/problem';
import { AuthApi } from '../services/auth-api';
import { ErrorAlert } from '../shared/error-alert';

const REASONS: Record<string, string> = {
  idle: 'Odjavljeni ste zbog neaktivnosti.',
  expired: 'Sesija je istekla. Prijavite se ponovo.',
  logout: 'Uspešno ste se odjavili.',
};

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule, ErrorAlert],
  template: `
    <main class="center-page">
      <section class="card narrow">
        <div class="brand">PSP · Dashboard</div>
        <h1>Prijava</h1>

        @if (reasonText()) {
          <div class="alert alert-info">{{ reasonText() }}</div>
        }
        <app-error-alert [messages]="errors()" />

        <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
          <div class="field">
            <label for="username">Korisničko ime</label>
            <input id="username" formControlName="username" autocomplete="username" />
            @if (form.controls.username.touched && form.controls.username.invalid) {
              <span class="error">Korisničko ime je obavezno.</span>
            }
          </div>
          <div class="field">
            <label for="password">Lozinka</label>
            <input id="password" type="password" formControlName="password" autocomplete="current-password" />
            @if (form.controls.password.touched && form.controls.password.invalid) {
              <span class="error">Lozinka je obavezna.</span>
            }
          </div>
          <button class="btn btn-primary btn-block" type="submit" [disabled]="loading()">
            {{ loading() ? 'Prijava…' : 'Prijavi se' }}
          </button>
        </form>
      </section>
    </main>
  `,
})
export class Login {
  private readonly auth = inject(AuthApi);
  private readonly tokens = inject(TokenStorage);

  readonly reason = input<string>();
  protected readonly loading = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    username: ['', [Validators.required, Validators.maxLength(100)]],
    password: ['', [Validators.required, Validators.maxLength(128)]],
  });

  constructor() {
    this.tokens.clear();
  }

  protected reasonText(): string {
    return REASONS[this.reason() ?? ''] ?? '';
  }

  submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.errors.set([]);
    const { username, password } = this.form.getRawValue();
    this.auth.login(username.trim(), password).subscribe({
      next: (response) => {
        this.loading.set(false);
        this.auth.continueWith(response);
      },
      error: (error) => {
        this.loading.set(false);
        this.form.controls.password.reset();
        this.errors.set(problemMessages(error));
      },
    });
  }
}
