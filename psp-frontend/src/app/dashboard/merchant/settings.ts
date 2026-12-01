import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { problemMessages } from '../../core/problem';
import { MerchantSettings } from '../models';
import { MerchantApi } from '../services/merchant-api';
import { ErrorAlert } from '../shared/error-alert';
import { httpsUrlValidator } from '../shared/validators';

const URL_VALIDATORS = [Validators.required, Validators.maxLength(500), httpsUrlValidator];

@Component({
  selector: 'app-settings',
  imports: [ReactiveFormsModule, ErrorAlert],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Podešavanja</h1>
        @if (settings(); as s) {
          <span class="muted">{{ s.name }} · <code>{{ s.merchantCode }}</code></span>
        }
      </div>
      <section class="card wide">
        <h2>Adrese za povratak i obaveštenja</h2>
        <p class="muted small">Adrese za povratak kupca posle plaćanja i za obaveštenja o statusu.</p>
        <app-error-alert [messages]="errors()" />
        @if (saved()) {
          <div class="alert alert-success">Podešavanja su sačuvana.</div>
        }
        <form [formGroup]="form" (ngSubmit)="save()" novalidate>
          @for (f of fields; track f.key) {
            <div class="field">
              <label [for]="f.key">{{ f.label }}</label>
              <input [id]="f.key" [formControlName]="f.key" [placeholder]="f.placeholder" />
              @if (form.get(f.key)?.touched && form.get(f.key)?.invalid) {
                <span class="error">Unesite ispravan https:// URL.</span>
              }
            </div>
          }
          <button class="btn btn-primary" type="submit" [disabled]="loading()">
            {{ loading() ? 'Čuvanje…' : 'Sačuvaj' }}
          </button>
        </form>
      </section>
    </div>
  `,
})
export class Settings implements OnInit {
  private readonly api = inject(MerchantApi);
  protected readonly settings = signal<MerchantSettings | null>(null);
  protected readonly loading = signal(false);
  protected readonly saved = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly fields = [
    { key: 'successUrl', label: 'Uspešno plaćanje (success URL)', placeholder: 'https://shop.example/payment/success' },
    { key: 'failedUrl', label: 'Neuspešno plaćanje (failed URL)', placeholder: 'https://shop.example/payment/failed' },
    { key: 'errorUrl', label: 'Greška (error URL)', placeholder: 'https://shop.example/payment/error' },
    { key: 'webhookUrl', label: 'Webhook za obaveštenja', placeholder: 'https://api.shop.example/payments/notifications' },
  ] as const;
  protected readonly form = inject(FormBuilder).nonNullable.group({
    successUrl: ['', URL_VALIDATORS],
    failedUrl: ['', URL_VALIDATORS],
    errorUrl: ['', URL_VALIDATORS],
    webhookUrl: ['', URL_VALIDATORS],
  });

  ngOnInit(): void {
    this.api.settings().subscribe({
      next: (s) => {
        this.settings.set(s);
        this.form.reset({
          successUrl: s.successUrl ?? '',
          failedUrl: s.failedUrl ?? '',
          errorUrl: s.errorUrl ?? '',
          webhookUrl: s.webhookUrl ?? '',
        });
      },
      error: (error) => this.errors.set(problemMessages(error)),
    });
  }

  save(): void {
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.loading.set(true);
    this.saved.set(false);
    this.errors.set([]);
    const v = this.form.getRawValue();
    this.api
      .updateSettings({
        successUrl: v.successUrl.trim(),
        failedUrl: v.failedUrl.trim(),
        errorUrl: v.errorUrl.trim(),
        webhookUrl: v.webhookUrl.trim(),
      })
      .subscribe({
        next: (s) => {
          this.loading.set(false);
          this.saved.set(true);
          this.settings.set(s);
        },
        error: (error) => {
          this.loading.set(false);
          this.errors.set(problemMessages(error));
        },
      });
  }
}
