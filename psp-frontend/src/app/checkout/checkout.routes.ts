import { Routes } from '@angular/router';

/** /pay/error and /pay/:token (the token is bound to CheckoutPage.token via component input binding). */
export const CHECKOUT_ROUTES: Routes = [
  {
    path: 'error',
    title: 'Greška pri plaćanju',
    loadComponent: () => import('./checkout-error').then((m) => m.CheckoutError),
  },
  {
    path: ':token',
    title: 'Plaćanje',
    loadComponent: () => import('./checkout-page').then((m) => m.CheckoutPage),
  },
];
