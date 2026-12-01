import { Routes } from '@angular/router';
import { homeGuard, roleGuard, scopeGuard } from './guards';
import { Shell } from './layout/shell';
import { Login } from './auth/login';

export const DASHBOARD_ROUTES: Routes = [
  { path: '', pathMatch: 'full', canActivate: [homeGuard], children: [] },
  { path: 'login', component: Login, title: 'Prijava – PSP' },
  {
    path: 'change-password',
    canActivate: [scopeGuard('PASSWORD_CHANGE')],
    loadComponent: () => import('./auth/change-password').then((m) => m.ChangePassword),
    title: 'Promena lozinke – PSP',
  },
  {
    path: 'mfa-setup',
    canActivate: [scopeGuard('MFA_SETUP')],
    loadComponent: () => import('./auth/mfa-setup').then((m) => m.MfaSetup),
    title: 'Dvofaktorska autentifikacija – PSP',
  },
  {
    path: 'mfa-verify',
    canActivate: [scopeGuard('MFA_PENDING')],
    loadComponent: () => import('./auth/mfa-verify').then((m) => m.MfaVerify),
    title: 'Verifikacija – PSP',
  },
  {
    path: '',
    component: Shell,
    children: [
      {
        path: 'admin',
        canActivate: [roleGuard('SUPER_ADMIN')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'merchants' },
          {
            path: 'merchants',
            loadComponent: () => import('./admin/merchants').then((m) => m.Merchants),
            title: 'Klijenti – PSP',
          },
          {
            path: 'merchants/new',
            loadComponent: () => import('./admin/merchant-new').then((m) => m.MerchantNew),
            title: 'Novi klijent – PSP',
          },
          {
            path: 'payment-methods',
            loadComponent: () => import('./admin/payment-methods').then((m) => m.AdminPaymentMethods),
            title: 'Načini plaćanja – PSP',
          },
          {
            path: 'audit-log',
            loadComponent: () => import('./admin/audit-log').then((m) => m.AuditLog),
            title: 'Audit log – PSP',
          },
        ],
      },
      {
        path: 'merchant',
        canActivate: [roleGuard('MERCHANT_ADMIN')],
        children: [
          { path: '', pathMatch: 'full', redirectTo: 'settings' },
          {
            path: 'settings',
            loadComponent: () => import('./merchant/settings').then((m) => m.Settings),
            title: 'Podešavanja – PSP',
          },
          {
            path: 'payment-methods',
            loadComponent: () =>
              import('./merchant/payment-methods').then((m) => m.MerchantPaymentMethods),
            title: 'Načini plaćanja – PSP',
          },
          {
            path: 'credentials',
            loadComponent: () => import('./merchant/credentials').then((m) => m.CredentialsPage),
            title: 'Ključevi – PSP',
          },
          {
            path: 'transactions',
            loadComponent: () => import('./merchant/transactions').then((m) => m.Transactions),
            title: 'Transakcije – PSP',
          },
        ],
      },
    ],
  },
  { path: '**', redirectTo: '' },
];
