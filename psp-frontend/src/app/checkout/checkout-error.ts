import { Component } from '@angular/core';

/** Shown when the customer returns from a provider with an unknown or invalid payment. */
@Component({
  selector: 'app-checkout-error',
  template: `
    <main class="center-page">
      <section class="card narrow text-center">
        <div class="brand">PSP · Plaćanje</div>
        <h1>Došlo je do greške pri plaćanju</h1>
        <p class="muted">
          Plaćanje nije moguće potvrditi. Vratite se na sajt prodavca i proverite status porudžbine
          ili pokušajte ponovo.
        </p>
      </section>
    </main>
  `,
})
export class CheckoutError {}
