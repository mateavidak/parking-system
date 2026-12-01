import { Component, computed, effect, inject, input, output, signal } from '@angular/core';
import { FormControl, FormRecord, ReactiveFormsModule, Validators } from '@angular/forms';
import { problemMessages } from '../../core/problem';
import { MerchantPaymentMethod } from '../models';
import { MerchantApi } from '../services/merchant-api';
import { ErrorAlert } from '../shared/error-alert';

const SECRET_KEY = /key|secret|password/i;

/**
 * One payment method of the merchant. Form fields come from requiredConfigFields in the backend
 * response (PSP configuration); an empty list means any JSON object.
 */
@Component({
  selector: 'app-method-card',
  imports: [ReactiveFormsModule, ErrorAlert],
  styles: `
    :host { display: block; }
    .head { display: flex; justify-content: space-between; align-items: flex-start; gap: 0.75rem; margin-bottom: 0.75rem; }
    .head h3 { margin: 0 0 0.25rem; }
    .card { height: 100%; }
    .card.on { border-color: var(--pink-300); }
  `,
  template: `
    <section class="card" [class.on]="method().active">
      <div class="head">
        <div>
          <h3>{{ method().name }}</h3>
          <code class="small">{{ method().code }}</code>
          <span class="badge" style="margin-left: 0.4rem">{{ method().pluginType }}</span>
        </div>
        <label class="switch" [title]="method().active ? 'Deaktiviraj' : 'Aktiviraj'">
          <input type="checkbox" [checked]="method().active" [disabled]="busy()" (change)="toggle($event)" />
          <span class="track"></span>
        </label>
      </div>
      <p class="small">
        <span class="badge" [class.badge-success]="method().active" [class.badge-muted]="!method().active">
          {{ method().active ? 'Aktivan' : 'Neaktivan' }}</span>
        @if (!method().configured) { <span class="badge badge-muted">Nije podešen</span> }
      </p>
      <app-error-alert [messages]="errors()" />
      @if (notice()) {
        <div class="alert alert-success">{{ notice() }}</div>
      }

      <form [formGroup]="form" (ngSubmit)="saveConfig()" novalidate>
        @if (isFreeJson()) {
          <div class="field">
            <label [for]="method().code + '-json'">Podešavanja (JSON objekat)</label>
            <textarea [id]="method().code + '-json'" [formControl]="jsonControl"></textarea>
            <span class="hint">Podešavanja u JSON formatu.</span>
          </div>
        } @else {
          @for (field of method().requiredConfigFields; track field) {
            <div class="field">
              <label [for]="method().code + '-' + field">{{ field }}</label>
              <input [id]="method().code + '-' + field" [formControlName]="field"
                     [type]="isSecret(field) ? 'password' : 'text'" autocomplete="off" />
              @if (isSecret(field) && method().configured) {
                <span class="hint">Ostavite •••• da zadržite sačuvanu vrednost.</span>
              }
            </div>
          }
        }
        <button class="btn btn-outline btn-sm" type="submit" [disabled]="busy()">Sačuvaj podešavanja</button>
      </form>
    </section>
  `,
})
export class MethodCard {
  private readonly api = inject(MerchantApi);
  readonly method = input.required<MerchantPaymentMethod>();
  readonly changed = output<MerchantPaymentMethod>();
  protected readonly busy = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly notice = signal('');
  protected readonly isFreeJson = computed(() => this.method().requiredConfigFields.length === 0);
  protected readonly form = new FormRecord<FormControl<string>>({});
  protected readonly jsonControl = new FormControl('{}', { nonNullable: true });

  constructor() {
    effect(() => this.buildForm(this.method()));
  }

  protected isSecret(field: string): boolean {
    return SECRET_KEY.test(field);
  }

  toggle(event: Event): void {
    const input = event.target as HTMLInputElement;
    const active = input.checked;
    input.checked = this.method().active;
    const body: { active: boolean; config?: Record<string, unknown> } = { active };
    if (active && !this.method().configured) {
      const config = this.readConfig();
      if (!config) {
        return;
      }
      body.config = config;
    }
    this.send(body, active ? 'Način plaćanja je aktiviran.' : 'Način plaćanja je deaktiviran.');
  }

  saveConfig(): void {
    const config = this.readConfig();
    if (config) {
      this.send({ active: this.method().active, config }, 'Podešavanja su sačuvana.');
    }
  }

  private readConfig(): Record<string, unknown> | null {
    this.errors.set([]);
    if (this.isFreeJson()) {
      try {
        const parsed: unknown = JSON.parse(this.jsonControl.value || '{}');
        if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
          throw new Error();
        }
        return parsed as Record<string, unknown>;
      } catch {
        this.errors.set(['Podešavanja moraju biti JSON objekat.']);
        return null;
      }
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.errors.set(['Popunite sva polja podešavanja.']);
      return null;
    }
    const config: Record<string, unknown> = {};
    for (const [key, control] of Object.entries(this.form.controls)) {
      config[key] = control.value.trim();
    }
    return config;
  }

  private send(body: { active: boolean; config?: Record<string, unknown> }, message: string): void {
    this.busy.set(true);
    this.errors.set([]);
    this.notice.set('');
    this.api.updatePaymentMethod(this.method().code, body).subscribe({
      next: (updated) => {
        this.busy.set(false);
        this.notice.set(message);
        this.changed.emit(updated);
      },
      error: (error) => {
        this.busy.set(false);
        this.errors.set(problemMessages(error));
      },
    });
  }

  private buildForm(method: MerchantPaymentMethod): void {
    const masked = method.maskedConfig ?? {};
    for (const key of Object.keys(this.form.controls)) {
      this.form.removeControl(key);
    }
    for (const field of method.requiredConfigFields) {
      const value = masked[field];
      this.form.addControl(
        field,
        new FormControl(value === undefined || value === null ? '' : String(value), {
          nonNullable: true,
          validators: [Validators.required, Validators.maxLength(500)],
        }),
      );
    }
    this.jsonControl.setValue(JSON.stringify(masked, null, 2));
  }
}
