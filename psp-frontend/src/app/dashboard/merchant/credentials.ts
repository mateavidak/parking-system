import { Component, computed, inject, signal } from '@angular/core';
import { problemMessages } from '../../core/problem';
import { Credentials } from '../models';
import { MerchantApi } from '../services/merchant-api';
import { ErrorAlert } from '../shared/error-alert';
import { SecretList } from '../shared/secret-list';

@Component({
  selector: 'app-credentials',
  imports: [ErrorAlert, SecretList],
  template: `
    <div class="page">
      <div class="page-header"><h1>API ključ i zajednička tajna</h1></div>
      <section class="card wide stack">
        <p class="muted">Ključevi za povezivanje vašeg sistema sa PSP-om. Postojeće vrednosti se ne mogu ponovo prikazati.</p>
        <app-error-alert [messages]="errors()" />

        @if (credentials()) {
          <app-secret-list [entries]="entries()" />
          <div><button class="btn btn-outline" type="button" (click)="credentials.set(null)">Zatvori</button></div>
        } @else if (confirming()) {
          <div class="alert alert-warning">Stari ključevi prestaju da važe odmah.</div>
          <div class="row">
            <button class="btn btn-primary" type="button" [disabled]="loading()" (click)="rotate()">
              {{ loading() ? 'Generisanje…' : 'Generiši' }}
            </button>
            <button class="btn btn-outline" type="button" (click)="confirming.set(false)">Odustani</button>
          </div>
        } @else {
          <div><button class="btn btn-primary" type="button" (click)="confirming.set(true)">Generiši nove ključeve</button></div>
        }
      </section>
    </div>
  `,
})
export class CredentialsPage {
  private readonly api = inject(MerchantApi);
  protected readonly credentials = signal<Credentials | null>(null);
  protected readonly confirming = signal(false);
  protected readonly loading = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly entries = computed(() => {
    const c = this.credentials();
    return c
      ? [
          { label: 'Merchant ID', value: c.merchantCode },
          { label: 'API ključ', value: c.apiKey },
          { label: 'Zajednička tajna', value: c.sharedSecret },
        ]
      : [];
  });

  rotate(): void {
    this.loading.set(true);
    this.errors.set([]);
    this.api.rotateCredentials().subscribe({
      next: (result) => {
        this.loading.set(false);
        this.confirming.set(false);
        this.credentials.set(result);
      },
      error: (error) => {
        this.loading.set(false);
        this.errors.set(problemMessages(error));
      },
    });
  }
}
