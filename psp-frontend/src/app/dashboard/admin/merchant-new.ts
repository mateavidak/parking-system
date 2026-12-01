import { Component, computed, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { problemMessages } from '../../core/problem';
import { CreateMerchantResponse } from '../models';
import { AdminApi } from '../services/admin-api';
import { ErrorAlert } from '../shared/error-alert';
import { SecretList } from '../shared/secret-list';

@Component({
  selector: 'app-merchant-new',
  imports: [ReactiveFormsModule, RouterLink, ErrorAlert, SecretList],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Novi klijent</h1>
        <a class="btn btn-outline" routerLink="/dashboard/admin/merchants">← Klijenti</a>
      </div>

      @if (created(); as c) {
        <section class="card wide stack">
          <h2>Klijent je registrovan</h2>
          <app-secret-list [entries]="entries()" />
          <div><a class="btn btn-primary" routerLink="/dashboard/admin/merchants">Završi</a></div>
        </section>
      } @else {
        <section class="card wide">
          <app-error-alert [messages]="errors()" />
          <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
            <div class="field">
              <label for="name">Naziv klijenta</label>
              <input id="name" formControlName="name" placeholder="npr. Web shop" />
              @if (form.controls.name.touched && form.controls.name.invalid) {
                <span class="error">Naziv je obavezan.</span>
              }
            </div>
            <div class="field">
              <label for="username">Korisničko ime administratora</label>
              <input id="username" formControlName="adminUsername" autocomplete="off" />
              <span class="hint">Slova, cifre, tačka, crtica i donja crta.</span>
              @if (form.controls.adminUsername.touched && form.controls.adminUsername.invalid) {
                <span class="error">Korisničko ime nije ispravno.</span>
              }
            </div>
            <div class="field">
              <label for="email">E-mail administratora</label>
              <input id="email" type="email" formControlName="adminEmail" autocomplete="off" />
              @if (form.controls.adminEmail.touched && form.controls.adminEmail.invalid) {
                <span class="error">Unesite ispravnu e-mail adresu.</span>
              }
            </div>
            <button class="btn btn-primary" type="submit" [disabled]="loading()">
              {{ loading() ? 'Registracija…' : 'Registruj klijenta' }}
            </button>
          </form>
        </section>
      }
    </div>
  `,
})
export class MerchantNew {
  private readonly api = inject(AdminApi);
  /** Kept only in memory of this page; shown once. */
  protected readonly created = signal<CreateMerchantResponse | null>(null);
  protected readonly loading = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    name: ['', [Validators.required, Validators.maxLength(150)]],
    adminUsername: ['', [Validators.required, Validators.pattern(/^[A-Za-z0-9._-]{3,100}$/)]],
    adminEmail: ['', [Validators.required, Validators.email, Validators.maxLength(255)]],
  });
  protected readonly entries = computed(() => {
    const c = this.created();
    return c
      ? [
          { label: 'Merchant ID', value: c.merchantCode },
          { label: 'API ključ', value: c.apiKey },
          { label: 'Zajednička tajna', value: c.sharedSecret },
          { label: 'Korisničko ime administratora', value: c.adminUsername },
          { label: 'Privremena lozinka', value: c.temporaryPassword },
        ]
      : [];
  });

  submit(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.errors.set([]);
    const value = this.form.getRawValue();
    this.api
      .createMerchant({
        name: value.name.trim(),
        adminUsername: value.adminUsername.trim(),
        adminEmail: value.adminEmail.trim(),
      })
      .subscribe({
        next: (result) => {
          this.loading.set(false);
          this.created.set(result);
        },
        error: (error) => {
          this.loading.set(false);
          this.errors.set(problemMessages(error));
        },
      });
  }

}
