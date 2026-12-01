import { Component, OnInit, computed, inject, signal } from '@angular/core';
import { problemMessages } from '../../core/problem';
import { MerchantPaymentMethod } from '../models';
import { MerchantApi } from '../services/merchant-api';
import { ErrorAlert } from '../shared/error-alert';
import { MethodCard } from './method-card';

@Component({
  selector: 'app-merchant-payment-methods',
  imports: [ErrorAlert, MethodCard],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Načini plaćanja</h1>
        <span class="badge">Aktivno: {{ activeCount() }}</span>
      </div>
      <p class="muted">Kupcima se prikazuju samo aktivni načini plaćanja. Bar jedan mora ostati aktivan.</p>
      <app-error-alert [messages]="errors()" />
      <div class="grid">
        @for (m of methods(); track m.code) {
          <app-method-card [method]="m" (changed)="replace($event)" />
        } @empty {
          <p class="muted">Učitavanje…</p>
        }
      </div>
    </div>
  `,
})
export class MerchantPaymentMethods implements OnInit {
  private readonly api = inject(MerchantApi);
  protected readonly methods = signal<MerchantPaymentMethod[]>([]);
  protected readonly errors = signal<string[]>([]);
  protected readonly activeCount = computed(() => this.methods().filter((m) => m.active).length);

  ngOnInit(): void {
    this.api.paymentMethods().subscribe({
      next: (list) => this.methods.set(list),
      error: (error) => this.errors.set(problemMessages(error)),
    });
  }

  replace(updated: MerchantPaymentMethod): void {
    this.methods.update((list) => list.map((m) => (m.code === updated.code ? updated : m)));
  }
}
