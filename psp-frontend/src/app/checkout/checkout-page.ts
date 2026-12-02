import { DecimalPipe } from '@angular/common';
import { Component, DestroyRef, OnInit, computed, inject, input, signal } from '@angular/core';
import { CheckoutApi, CheckoutView } from './checkout-api';
import { checkoutMessage, isTerminal } from './checkout-messages';

/**
 * PSP payment page: shows what is being paid (text only) and lets the customer choose one of the
 * payment methods the backend returned (active for the merchant and globally). The payment itself
 * happens at the provider (e.g. the bank page); this page never decides the payment status.
 */
@Component({
  selector: 'app-checkout-page',
  imports: [DecimalPipe],
  styles: `
    .summary {
      display: grid;
      grid-template-columns: auto 1fr;
      gap: 0.4rem 1rem;
      margin: 0 0 1rem;
    }
    .summary dt {
      color: #5a6878;
    }
    .summary dd {
      margin: 0;
      text-align: right;
      font-weight: 600;
      word-break: break-all;
    }
    .amount {
      font-size: 1.35rem;
    }
    .timer {
      margin-bottom: 1rem;
    }
    .methods {
      display: grid;
      gap: 0.6rem;
      margin: 0 0 1.25rem;
      padding: 0;
      border: 0;
    }
    .method {
      display: flex;
      align-items: center;
      gap: 0.75rem;
      padding: 0.85rem 1rem;
      border: 2px solid #d0d7de;
      border-radius: 10px;
      cursor: pointer;
    }
    .method.selected {
      border-color: #0b5cad;
      background: #f3f7fc;
    }
    .method input {
      width: auto;
      margin: 0;
    }
    legend {
      font-weight: 600;
      margin-bottom: 0.5rem;
    }
  `,
  template: `
    <main class="center-page">
      <section class="card narrow">
        <div class="brand">PSP · Plaćanje</div>
        <h1>Plaćanje</h1>

        @if (loading()) {
          <p class="muted">Učitavanje…</p>
        } @else if (view(); as v) {
          <dl class="summary">
            <dt>Prodavac</dt>
            <dd id="merchant-name">{{ v.merchantName }}</dd>
            <dt>Broj naloga</dt>
            <dd class="mono small">{{ v.merchantOrderId }}</dd>
            <dt>Iznos</dt>
            <dd id="amount" class="amount">{{ v.amount | number: '1.2-2' }} {{ v.currency }}</dd>
          </dl>

          @if (expired()) {
            <div class="alert alert-warning" id="expired">Link za plaćanje je istekao</div>
          } @else {
            <div class="alert alert-info timer" id="timer">
              Link ističe za <strong>{{ timeLeft() }}</strong>
            </div>
          }

          @if (error(); as message) {
            <div class="alert alert-error" id="error">{{ message }}</div>
          }

          @if (v.methods.length === 0) {
            <p class="muted">Nema dostupnih načina plaćanja.</p>
          } @else {
            <fieldset class="methods" [disabled]="locked()">
              <legend>Izaberite način plaćanja</legend>
              @for (method of v.methods; track method.code) {
                <label class="method" [class.selected]="selected() === method.code">
                  <input
                    type="radio"
                    name="method"
                    [value]="method.code"
                    [checked]="selected() === method.code"
                    (change)="selected.set(method.code)"
                  />
                  <span>{{ method.name }}</span>
                </label>
              }
            </fieldset>
          }

          <button
            id="continue"
            class="btn btn-primary btn-block"
            type="button"
            [disabled]="!selected() || locked()"
            (click)="continue()"
          >
            {{ submitting() ? 'Preusmeravanje…' : 'Nastavi na plaćanje' }}
          </button>
        } @else {
          <div class="alert alert-error" id="error">{{ error() }}</div>
        }
      </section>
    </main>
  `,
})
export class CheckoutPage implements OnInit {
  private readonly api = inject(CheckoutApi);
  private readonly destroyRef = inject(DestroyRef);

  /** One-time token from the route /pay/:token. */
  readonly token = input.required<string>();

  protected readonly loading = signal(true);
  protected readonly view = signal<CheckoutView | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly selected = signal<string | null>(null);
  protected readonly submitting = signal(false);
  protected readonly terminal = signal(false);
  private readonly now = signal(Date.now());

  protected readonly secondsLeft = computed(() => {
    const v = this.view();
    return v ? Math.max(0, Math.floor((Date.parse(v.expiresAt) - this.now()) / 1000)) : 0;
  });
  protected readonly expired = computed(() => this.view() !== null && this.secondsLeft() <= 0);
  protected readonly locked = computed(
    () => this.submitting() || this.expired() || this.terminal(),
  );
  protected readonly timeLeft = computed(() => {
    const s = this.secondsLeft();
    return `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
  });

  ngOnInit(): void {
    const timer = setInterval(() => this.now.set(Date.now()), 1000);
    this.destroyRef.onDestroy(() => clearInterval(timer));
    this.api.get(this.token()).subscribe({
      next: (view) => {
        this.view.set(view);
        const preselected =
          view.selectedMethod ?? (view.methods.length === 1 ? view.methods[0].code : null);
        this.selected.set(preselected);
        this.loading.set(false);
      },
      error: (error: unknown) => {
        this.error.set(checkoutMessage(error));
        this.loading.set(false);
      },
    });
  }

  protected continue(): void {
    const method = this.selected();
    if (!method || this.locked()) {
      return;
    }
    this.submitting.set(true);
    this.error.set(null);
    this.api.selectMethod(this.token(), method).subscribe({
      next: ({ redirectUrl }) => this.redirect(redirectUrl),
      error: (error: unknown) => {
        this.error.set(checkoutMessage(error));
        this.terminal.set(isTerminal(error));
        this.submitting.set(false);
      },
    });
  }

  /** Full page navigation to the provider (e.g. the bank form). */
  protected redirect(url: string): void {
    window.location.href = url;
  }
}
