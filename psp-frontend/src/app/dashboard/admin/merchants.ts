import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { problemMessages } from '../../core/problem';
import { MerchantSummary, ResetPasswordResponse } from '../models';
import { AdminApi } from '../services/admin-api';
import { ErrorAlert } from '../shared/error-alert';
import { SecretList } from '../shared/secret-list';

@Component({
  selector: 'app-merchants',
  imports: [RouterLink, DatePipe, ErrorAlert, SecretList],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Klijenti</h1>
        <a class="btn btn-primary" routerLink="/dashboard/admin/merchants/new">+ Novi klijent</a>
      </div>
      <app-error-alert [messages]="errors()" />
      @if (notice()) {
        <div class="alert alert-success">{{ notice() }}</div>
      }
      @if (reset(); as r) {
        <section class="card stack" style="margin-bottom: 1rem">
          <h2>Nova privremena lozinka za {{ r.adminUsername }}</h2>
          <app-secret-list [entries]="[{ label: 'Privremena lozinka', value: r.temporaryPassword }]" />
          <button class="btn btn-outline btn-sm" type="button" (click)="reset.set(null)">Sakrij</button>
        </section>
      }
      <div class="table-wrap">
        <table>
          <thead>
            <tr>
              <th>Kod</th><th>Naziv</th><th>Administrator</th><th>Status</th><th>Aktivni načini</th><th>Kreiran</th><th></th>
            </tr>
          </thead>
          <tbody>
            @for (m of merchants(); track m.id) {
              <tr>
                <td><code>{{ m.merchantCode }}</code></td>
                <td>{{ m.name }}</td>
                <td>{{ m.adminUsername ?? '—' }}</td>
                <td>
                  <span class="badge" [class.badge-success]="m.status === 'ACTIVE'" [class.badge-danger]="m.status === 'SUSPENDED'">
                    {{ m.status === 'ACTIVE' ? 'Aktivan' : 'Suspendovan' }}
                  </span>
                </td>
                <td>{{ m.activeMethodsCount }}</td>
                <td>{{ m.createdAt | date: 'dd.MM.yyyy. HH:mm' }}</td>
                <td class="actions">
                  @if (m.status === 'ACTIVE') {
                    <button class="btn btn-danger btn-sm" type="button" [disabled]="busy()" (click)="setStatus(m, 'SUSPENDED')">Suspenduj</button>
                  } @else {
                    <button class="btn btn-outline btn-sm" type="button" [disabled]="busy()" (click)="setStatus(m, 'ACTIVE')">Aktiviraj</button>
                  }
                  <button class="btn btn-outline btn-sm" type="button" [disabled]="busy()" (click)="resetPassword(m)">Resetuj lozinku</button>
                  <button class="btn btn-outline btn-sm" type="button" [disabled]="busy()" (click)="resetMfa(m)">Resetuj MFA</button>
                </td>
              </tr>
            } @empty {
              <tr><td colspan="7" class="empty">{{ loading() ? 'Učitavanje…' : 'Nema registrovanih klijenata.' }}</td></tr>
            }
          </tbody>
        </table>
      </div>
    </div>
  `,
})
export class Merchants implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly merchants = signal<MerchantSummary[]>([]);
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly notice = signal('');
  protected readonly reset = signal<ResetPasswordResponse | null>(null);

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.api.merchants().subscribe({
      next: (list) => {
        this.merchants.set(list);
        this.loading.set(false);
      },
      error: (error) => {
        this.loading.set(false);
        this.errors.set(problemMessages(error));
      },
    });
  }

  setStatus(merchant: MerchantSummary, status: 'ACTIVE' | 'SUSPENDED'): void {
    const question =
      status === 'SUSPENDED'
        ? `Suspendovati klijenta „${merchant.name}“?`
        : `Aktivirati klijenta „${merchant.name}“?`;
    if (!confirm(question)) {
      return;
    }
    this.run(this.api.changeMerchantStatus(merchant.id, status), () => {
      this.notice.set(status === 'SUSPENDED' ? 'Klijent je suspendovan.' : 'Klijent je aktiviran.');
      this.load();
    });
  }

  resetPassword(merchant: MerchantSummary): void {
    if (!confirm(`Resetovati lozinku administratora klijenta „${merchant.name}“?`)) {
      return;
    }
    this.run(this.api.resetAdminPassword(merchant.id), (result) => {
      this.notice.set('');
      this.reset.set(result);
    });
  }

  resetMfa(merchant: MerchantSummary): void {
    if (!confirm(`Resetovati MFA administratora klijenta „${merchant.name}“?`)) {
      return;
    }
    this.run(this.api.resetAdminMfa(merchant.id), () => {
      this.notice.set('MFA je resetovan. Klijent ga ponovo podešava pri sledećoj prijavi.');
    });
  }

  private run<T>(request: Observable<T>, onSuccess: (value: T) => void): void {
    this.busy.set(true);
    this.errors.set([]);
    this.notice.set('');
    request.subscribe({
      next: (value) => {
        this.busy.set(false);
        onSuccess(value);
      },
      error: (error) => {
        this.busy.set(false);
        this.errors.set(problemMessages(error));
      },
    });
  }
}
