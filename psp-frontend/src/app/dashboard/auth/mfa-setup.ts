import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { problemMessages } from '../../core/problem';
import { MfaSetupResponse } from '../models';
import { AuthApi } from '../services/auth-api';
import { CopyButton } from '../shared/copy-button';
import { ErrorAlert } from '../shared/error-alert';
import { SIX_DIGITS } from '../shared/validators';

@Component({
  selector: 'app-mfa-setup',
  imports: [ReactiveFormsModule, ErrorAlert, CopyButton, RouterLink],
  styles: `
    .qr { display: grid; place-items: center; background: var(--pink-50); border-radius: 12px; padding: 1rem; margin: 0.5rem 0; }
    .qr img { width: 220px; height: 220px; image-rendering: pixelated; background: #fff; border-radius: 8px; }
    .link { background: none; border: none; padding: 0; font: inherit; font-size: 0.85rem; color: var(--muted); text-decoration: underline; cursor: pointer; }
    .manual { display: flex; gap: 0.5rem; align-items: center; justify-content: space-between; margin-top: 0.5rem; }
    .key-row { text-align: center; margin-bottom: 1rem; }
  `,
  template: `
    <main class="center-page">
      <section class="card narrow">
        <div class="brand">PSP · Dashboard</div>
        <h1>Dvofaktorska autentifikacija</h1>
        <p class="muted">Skenirajte QR kod aplikacijom Google ili Microsoft Authenticator i unesite kod.</p>
        <app-error-alert [messages]="errors()" />

        @if (setup(); as data) {
          <div class="qr"><img [src]="data.qrCodeDataUri" alt="QR kod" /></div>
          <div class="key-row">
            @if (showKey()) {
              <div class="manual">
                <code>{{ data.secretForManualEntry }}</code>
                <app-copy-button [value]="data.secretForManualEntry" />
              </div>
            } @else {
              <button type="button" class="link" (click)="showKey.set(true)">Ne možete da skenirate? Prikaži ključ</button>
            }
          </div>
          <form [formGroup]="form" (ngSubmit)="confirm()" novalidate>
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
        } @else if (!errors().length) {
          <p class="muted text-center">Učitavanje…</p>
        }
        <p class="text-center small"><a routerLink="/dashboard/login">Nazad na prijavu</a></p>
      </section>
    </main>
  `,
})
export class MfaSetup implements OnInit {
  private readonly auth = inject(AuthApi);
  protected readonly setup = signal<MfaSetupResponse | null>(null);
  protected readonly showKey = signal(false);
  protected readonly loading = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    code: ['', [Validators.required, Validators.pattern(SIX_DIGITS)]],
  });

  ngOnInit(): void {
    this.auth.setupMfa().subscribe({
      next: (data) => this.setup.set(data),
      error: (error) => this.errors.set(problemMessages(error)),
    });
  }

  confirm(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.errors.set([]);
    this.auth.confirmMfa(this.form.getRawValue().code).subscribe({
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
