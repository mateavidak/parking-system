import { DatePipe } from '@angular/common';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule } from '@angular/forms';
import { problemMessages } from '../../core/problem';
import { AuditLogEntry, Page } from '../models';
import { AdminApi } from '../services/admin-api';
import { ErrorAlert } from '../shared/error-alert';

const PAGE_SIZE = 20;

@Component({
  selector: 'app-audit-log',
  imports: [ReactiveFormsModule, DatePipe, ErrorAlert],
  template: `
    <div class="page">
      <div class="page-header"><h1>Audit log</h1></div>
      <section class="card" style="margin-bottom: 1rem">
        <form class="row" [formGroup]="filters" (ngSubmit)="search(0)">
          <div class="field"><label for="from">Od</label><input id="from" type="datetime-local" formControlName="from" /></div>
          <div class="field"><label for="to">Do</label><input id="to" type="datetime-local" formControlName="to" /></div>
          <div class="field"><label for="actor">Korisnik</label><input id="actor" formControlName="actor" /></div>
          <div class="field"><label for="action">Akcija</label><input id="action" formControlName="action" placeholder="npr. LOGIN" /></div>
          <div class="field">
            <label for="outcome">Ishod</label>
            <select id="outcome" formControlName="outcome">
              <option value="">Svi</option>
              <option value="SUCCESS">Uspeh</option>
              <option value="FAILURE">Neuspeh</option>
            </select>
          </div>
          <div class="field" style="flex: 0">
            <button class="btn btn-primary" type="submit">Pretraži</button>
          </div>
        </form>
      </section>
      <app-error-alert [messages]="errors()" />

      <div class="table-wrap">
        <table>
          <thead>
            <tr><th>Vreme</th><th>Korisnik</th><th>Akcija</th><th>Ishod</th><th>Objekat</th><th>Detalji</th><th>Correlation ID</th></tr>
          </thead>
          <tbody>
            @for (e of page()?.content ?? []; track e.id) {
              <tr>
                <td class="small">{{ e.createdAt | date: 'dd.MM.yyyy. HH:mm:ss' }}</td>
                <td>{{ e.actor ?? '—' }}</td>
                <td><code>{{ e.action }}</code></td>
                <td>
                  <span class="badge" [class.badge-success]="e.outcome === 'SUCCESS'" [class.badge-danger]="e.outcome === 'FAILURE'">
                    {{ e.outcome === 'SUCCESS' ? 'Uspeh' : 'Neuspeh' }}
                  </span>
                </td>
                <td class="small">{{ e.entityType ?? '' }} <code>{{ e.entityId ?? '' }}</code></td>
                <td class="small">{{ e.details ?? '' }}</td>
                <td class="small"><code>{{ e.correlationId ?? '' }}</code></td>
              </tr>
            } @empty {
              <tr><td colspan="7" class="empty">Nema zapisa za izabrane filtere.</td></tr>
            }
          </tbody>
        </table>
      </div>
      @if (page(); as p) {
        <div class="pager">
          <span class="muted small">Ukupno {{ p.totalElements }} · strana {{ p.page + 1 }} / {{ p.totalPages || 1 }}</span>
          <button class="btn btn-outline btn-sm" type="button" [disabled]="p.page === 0" (click)="search(p.page - 1)">← Prethodna</button>
          <button class="btn btn-outline btn-sm" type="button" [disabled]="p.page + 1 >= p.totalPages" (click)="search(p.page + 1)">Sledeća →</button>
        </div>
      }
    </div>
  `,
})
export class AuditLog implements OnInit {
  private readonly api = inject(AdminApi);
  protected readonly page = signal<Page<AuditLogEntry> | null>(null);
  protected readonly errors = signal<string[]>([]);
  protected readonly filters = inject(FormBuilder).nonNullable.group({
    from: [''],
    to: [''],
    actor: [''],
    action: [''],
    outcome: [''],
  });

  ngOnInit(): void {
    this.search(0);
  }

  search(page: number): void {
    const f = this.filters.getRawValue();
    this.errors.set([]);
    this.api
      .auditLogs({
        from: toIso(f.from),
        to: toIso(f.to),
        actor: f.actor.trim(),
        action: f.action.trim().toUpperCase(),
        outcome: f.outcome,
        page,
        size: PAGE_SIZE,
      })
      .subscribe({
        next: (result) => this.page.set(result),
        error: (error) => this.errors.set(problemMessages(error)),
      });
  }
}

/** datetime-local (local time) to ISO-8601 UTC. */
function toIso(local: string): string | undefined {
  return local ? new Date(local).toISOString() : undefined;
}
