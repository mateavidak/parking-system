import { Routes } from '@angular/router';

/*
 * Root routes. Only prompt A (PSP dashboard) changes this file and app.config.ts.
 * Prompt B (card payment) changes ONLY src/app/checkout/**.
 */
export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
  {
    path: 'pay',
    loadChildren: () => import('./checkout/checkout.routes').then((m) => m.CHECKOUT_ROUTES),
  },
  {
    path: 'dashboard',
    loadChildren: () => import('./dashboard/dashboard.routes').then((m) => m.DASHBOARD_ROUTES),
  },
  {
    path: '**',
    loadComponent: () => import('./not-found/not-found').then((m) => m.NotFound),
  },
];
