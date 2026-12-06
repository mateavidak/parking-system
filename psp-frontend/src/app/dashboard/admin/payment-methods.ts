import { HttpErrorResponse } from '@angular/common/http';
import { Component, OnInit, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Observable } from 'rxjs';
import { problemMessages } from '../../core/problem';
import { PaymentMethodView } from '../models';
import { AdminApi } from '../services/admin-api';
import { ErrorAlert } from '../shared/error-alert';
import { httpsUrlValidator } from '../shared/validators';

/** One entry of "affectedMerchants" in the 409 answer to a global deactivation. */
export interface AffectedMerchant {
  merchantCode: string;
  name: string;
}

@Component({
  selector: 'app-admin-payment-methods',
  imports: [ReactiveFormsModule, ErrorAlert],
  template: `
    <div class="page">
      <div class="page-header">
        <h1>Načini plaćanja</h1>
        <button class="btn btn-outline" type="button" (click)="load()">Osveži</button>
      </div>
      <p class="muted">Isključen način plaćanja se ne prikazuje kupcima.</p>
      <app-error-alert [messages]="errors()" />
      @if (affected().length) {
        <div class="alert alert-error" id="affected-merchants">
          Klijenti bez drugog aktivnog načina plaćanja:
          <ul>
            @for (m of affected(); track m.merchantCode) {
              <li><code>{{ m.merchantCode }}</code> – {{ m.name }}</li>
            }
          </ul>
        </div>
      }
      @if (notice()) {
        <div class="alert alert-success">{{ notice() }}</div>
      }

      <div class="table-wrap">
        <table>
          <thead>
            <tr><th>Kod</th><th>Naziv</th><th>Tip</th><th>Adresa</th><th>Dostupnost</th><th>Aktivan</th><th></th></tr>
          </thead>
          <tbody>
            @for (m of methods(); track m.code) {
              <tr>
                <td><code>{{ m.code }}</code></td>
                @if (editing() === m.code) {
                  <td colspan="3">
                    <form class="row" [formGroup]="editForm" (ngSubmit)="saveEdit(m)">
                      <div class="field"><label>Naziv</label><input formControlName="name" /></div>
                      @if (m.pluginType === 'REMOTE') {
                        <div class="field"><label>Adresa</label><input formControlName="baseUrl" /></div>
                      }
                      <div class="field" style="flex: 0">
                        <button class="btn btn-primary btn-sm" type="submit" [disabled]="busy()">Sačuvaj</button>
                        <button class="btn btn-outline btn-sm" type="button" (click)="editing.set(null)">Odustani</button>
                      </div>
                    </form>
                  </td>
                } @else {
                  <td>{{ m.name }}</td>
                  <td><span class="badge">{{ m.pluginType }}</span></td>
                  <td class="small">{{ m.baseUrl ?? '—' }}</td>
                }
                <td>
                  @if (m.health === 'UP') { <span class="badge badge-success">Dostupan</span> }
                  @else if (m.health === 'DOWN') { <span class="badge badge-danger">Nedostupan</span> }
                  @else { <span class="badge badge-muted">interni</span> }
                </td>
                <td>
                  <label class="switch">
                    <input type="checkbox" [checked]="m.active" [disabled]="busy()" (change)="toggle(m, $event)" />
                    <span class="track"></span>{{ m.active ? 'Da' : 'Ne' }}
                  </label>
                </td>
                <td class="actions">
                  @if (editing() !== m.code) {
                    <button class="btn btn-outline btn-sm" type="button" (click)="startEdit(m)">Izmeni</button>
                  }
                </td>
              </tr>
            } @empty {
              <tr><td colspan="7" class="empty">Učitavanje…</td></tr>
            }
          </tbody>
        </table>
      </div>

      <section class="card" style="margin-top: 1.5rem">
        <h2>Novi plugin</h2>
        <p class="muted small">Plugin mora biti dostupan na navedenoj adresi.</p>
        <app-error-alert [messages]="createErrors()" />
        <form class="row" [formGroup]="createForm" (ngSubmit)="create()" novalidate>
          <div class="field">
            <label for="code">Kod</label>
            <input id="code" formControlName="code" placeholder="npr. PAYONEER" />
            @if (createForm.controls.code.touched && createForm.controls.code.invalid) {
              <span class="error">2–30 znakova: velika slova, cifre i „_“; počinje slovom.</span>
            }
          </div>
          <div class="field">
            <label for="pname">Naziv</label>
            <input id="pname" formControlName="name" placeholder="npr. Payoneer" />
          </div>
          <div class="field">
            <label for="url">Adresa servisa</label>
            <input id="url" formControlName="baseUrl" placeholder="https://localhost:8448" />
            @if (createForm.controls.baseUrl.touched && createForm.controls.baseUrl.invalid) {
              <span class="error">Unesite ispravan https:// URL.</span>
            }
          </div>
          <div class="field" style="flex: 0">
            <button class="btn btn-primary" type="submit" [disabled]="busy()">
              {{ busy() ? 'Provera…' : 'Dodaj' }}
            </button>
          </div>
        </form>
      </section>
    </div>
  `,
})
export class AdminPaymentMethods implements OnInit {
  private readonly api = inject(AdminApi);
  private readonly fb = inject(FormBuilder).nonNullable;
  protected readonly methods = signal<PaymentMethodView[]>([]);
  protected readonly busy = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly createErrors = signal<string[]>([]);
  protected readonly notice = signal('');
  protected readonly affected = signal<AffectedMerchant[]>([]);
  protected readonly editing = signal<string | null>(null);
  protected readonly createForm = this.fb.group({
    code: ['', [Validators.required, Validators.pattern(/^[A-Z][A-Z0-9_]{1,29}$/)]],
    name: ['', [Validators.required, Validators.maxLength(100)]],
    baseUrl: ['', [Validators.required, Validators.maxLength(500), httpsUrlValidator]],
  });
  protected readonly editForm = this.fb.group({
    name: ['', [Validators.required, Validators.maxLength(100)]],
    baseUrl: ['', [Validators.maxLength(500), httpsUrlValidator]],
  });

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.api.paymentMethods().subscribe({
      next: (list) => this.methods.set(list),
      error: (error) => this.errors.set(problemMessages(error)),
    });
  }

  toggle(method: PaymentMethodView, event: Event): void {
    const input = event.target as HTMLInputElement;
    const active = input.checked;
    input.checked = method.active;
    this.run(
      this.api.changePaymentMethodStatus(method.code, active),
      this.errors,
      () => this.notice.set(`${method.name} je ${active ? 'uključen' : 'isključen'}.`),
      (error) => this.affected.set(affectedMerchants(error)),
    );
  }

  startEdit(method: PaymentMethodView): void {
    this.editing.set(method.code);
    this.editForm.reset({ name: method.name, baseUrl: method.baseUrl ?? '' });
  }

  saveEdit(method: PaymentMethodView): void {
    if (this.editForm.invalid) {
      this.editForm.markAllAsTouched();
      this.errors.set(['Naziv je obavezan, a adresa mora biti https:// URL.']);
      return;
    }
    const { name, baseUrl } = this.editForm.getRawValue();
    this.run(
      this.api.updatePaymentMethod(method.code, {
        name: name.trim(),
        baseUrl: method.pluginType === 'REMOTE' ? baseUrl.trim() : null,
      }),
      this.errors,
      () => {
        this.editing.set(null);
        this.notice.set('Izmene su sačuvane.');
      },
    );
  }

  create(): void {
    if (this.createForm.invalid) {
      this.createForm.markAllAsTouched();
      return;
    }
    const value = this.createForm.getRawValue();
    this.run(
      this.api.createPaymentMethod({
        code: value.code.trim(),
        name: value.name.trim(),
        baseUrl: value.baseUrl.trim(),
      }),
      this.createErrors,
      (created) => {
        this.createForm.reset();
        this.notice.set(`Plugin ${created.code} je dodat.`);
      },
    );
  }

  private run<T>(
    request: Observable<T>,
    errors: ReturnType<typeof signal<string[]>>,
    onSuccess: (value: T) => void,
    onError?: (error: unknown) => void,
  ): void {
    this.busy.set(true);
    this.errors.set([]);
    this.createErrors.set([]);
    this.affected.set([]);
    this.notice.set('');
    request.subscribe({
      next: (value) => {
        this.busy.set(false);
        onSuccess(value);
        this.load();
      },
      error: (error) => {
        this.busy.set(false);
        errors.set(problemMessages(error));
        onError?.(error);
      },
    });
  }
}

function affectedMerchants(error: unknown): AffectedMerchant[] {
  if (!(error instanceof HttpErrorResponse) || error.status !== 409) {
    return [];
  }
  const list = (error.error as { affectedMerchants?: AffectedMerchant[] } | null)?.affectedMerchants;
  return Array.isArray(list) ? list : [];
}
