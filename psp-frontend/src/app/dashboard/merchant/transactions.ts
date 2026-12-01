import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { problemMessages } from '../../core/problem';
import { Page, TRANSACTION_STATUSES, Transaction } from '../models';
import { MerchantApi } from '../services/merchant-api';
import { ErrorAlert } from '../shared/error-alert';

const PAGE_SIZE = 20;

@Component({
  selector: 'app-transactions',
  imports: [ReactiveFormsModule, DatePipe, CurrencyPipe, ErrorAlert],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Transakcije</h1>
        <div class="field" style="flex: 0 0 220px; margin: 0">
          <label for="status">Status</label>
          <select id="status" [formControl]="status" (change)="load(0)">
            <option value="">Svi</option>
            @for (s of statuses; track s) {
              <option [value]="s">{{ s }}</option>
            }
          </select>
        </div>
      </div>
      <app-error-alert [messages]="errors()" />
      <div class="table-wrap">
        <table>
          <thead>
            <tr><th>Porudžbina</th><th>PSP transakcija</th><th>Iznos</th><th>Status</th><th>Način</th><th>Kreirana</th><th>Izmenjena</th></tr>
          </thead>
          <tbody>
            @for (t of page()?.content ?? []; track t.pspTransactionId) {
              <tr>
                <td><code class="small">{{ t.merchantOrderId }}</code></td>
                <td><code class="small">{{ t.pspTransactionId }}</code></td>
                <td>{{ t.amount | currency: t.currency : 'code' : '1.2-2' }}</td>
                <td>
                  <span class="badge" [class.badge-success]="t.status === 'SUCCESS'"
                        [class.badge-danger]="t.status === 'FAILED' || t.status === 'ERROR'"
                        [class.badge-muted]="t.status === 'EXPIRED'">{{ t.status }}</span>
                </td>
                <td>{{ t.paymentMethodCode ?? '—' }}</td>
                <td class="small">{{ t.createdAt | date: 'dd.MM.yyyy. HH:mm' }}</td>
                <td class="small">{{ t.updatedAt | date: 'dd.MM.yyyy. HH:mm' }}</td>
              </tr>
            } @empty {
              <tr><td colspan="7" class="empty">Nema transakcija.</td></tr>
            }
          </tbody>
        </table>
      </div>
      @if (page(); as p) {
        <div class="pager">
          <span class="muted small">Ukupno {{ p.totalElements }} · strana {{ p.page + 1 }} / {{ p.totalPages || 1 }}</span>
          <button class="btn btn-outline btn-sm" type="button" [disabled]="p.page === 0" (click)="load(p.page - 1)">← Prethodna</button>
          <button class="btn btn-outline btn-sm" type="button" [disabled]="p.page + 1 >= p.totalPages" (click)="load(p.page + 1)">Sledeća →</button>
        </div>
      }
    </div>
  `,
})
export class Transactions implements OnInit {
  private readonly api = inject(MerchantApi);
  protected readonly statuses = TRANSACTION_STATUSES;
  protected readonly status = new FormControl('', { nonNullable: true });
  protected readonly page = signal<Page<Transaction> | null>(null);
  protected readonly errors = signal<string[]>([]);

  ngOnInit(): void {
    this.load(0);
  }

  load(page: number): void {
    this.errors.set([]);
    this.api.transactions(this.status.value, page, PAGE_SIZE).subscribe({
      next: (result) => this.page.set(result),
      error: (error) => this.errors.set(problemMessages(error)),
    });
  }
}
