import { Component } from '@angular/core';
import { Routes } from '@angular/router';

/** Placeholder; prompt B builds the payment page (it changes only src/app/checkout/**). */
@Component({
  selector: 'app-checkout-placeholder',
  template: `
    <main class="center-page">
      <section class="card narrow text-center">
        <h1>Stranica za plaćanje – u izradi</h1>
      </section>
    </main>
  `,
})
export class CheckoutPlaceholder {}

export const CHECKOUT_ROUTES: Routes = [{ path: '**', component: CheckoutPlaceholder }];
