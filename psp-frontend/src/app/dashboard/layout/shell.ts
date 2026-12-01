import { Component, OnDestroy, OnInit, computed, inject, signal } from '@angular/core';
import { RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { TokenStorage } from '../../core/token-storage';
import { Me } from '../models';
import { AuthApi } from '../services/auth-api';
import { IdleService } from '../services/idle.service';

interface NavItem {
  path: string;
  label: string;
}

const ADMIN_NAV: NavItem[] = [
  { path: '/dashboard/admin/merchants', label: 'Klijenti' },
  { path: '/dashboard/admin/payment-methods', label: 'Načini plaćanja' },
  { path: '/dashboard/admin/audit-log', label: 'Audit log' },
];

const MERCHANT_NAV: NavItem[] = [
  { path: '/dashboard/merchant/settings', label: 'Podešavanja' },
  { path: '/dashboard/merchant/payment-methods', label: 'Načini plaćanja' },
  { path: '/dashboard/merchant/credentials', label: 'Ključevi' },
  { path: '/dashboard/merchant/transactions', label: 'Transakcije' },
];

@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, RouterLinkActive],
  styles: `
    header { background: #fff; border-bottom: 1px solid var(--border); box-shadow: 0 2px 12px rgba(214, 51, 108, 0.06); position: sticky; top: 0; z-index: 10; }
    .bar { max-width: 1150px; margin: 0 auto; padding: 0.6rem 1.5rem; display: flex; align-items: center; gap: 1rem; flex-wrap: wrap; }
    .brand { margin: 0; }
    nav { display: flex; gap: 0.25rem; flex-wrap: wrap; flex: 1; }
    nav a { text-decoration: none; color: var(--muted); font-weight: 600; padding: 0.4rem 0.85rem; border-radius: 999px; }
    nav a:hover { background: var(--pink-50); color: var(--pink-800); }
    nav a.active { background: var(--pink-100); color: var(--pink-900); }
    .user { display: flex; align-items: center; gap: 0.6rem; font-size: 0.88rem; }
    .who { text-align: right; line-height: 1.2; }
    @media (max-width: 640px) { .bar { padding: 0.6rem 1rem; } .who { display: none; } }
  `,
  template: `
    <header>
      <div class="bar">
        <div class="brand">PSP</div>
        <nav aria-label="Glavni meni">
          @for (item of nav(); track item.path) {
            <a [routerLink]="item.path" routerLinkActive="active">{{ item.label }}</a>
          }
        </nav>
        <div class="user">
          @if (me(); as user) {
            <div class="who">
              <strong>{{ user.username }}</strong><br />
              <span class="muted small">{{ user.merchantName ?? 'Super admin' }}</span>
            </div>
          }
          <button type="button" class="btn btn-outline btn-sm" (click)="logout()">Odjava</button>
        </div>
      </div>
    </header>
    <router-outlet />
  `,
})
export class Shell implements OnInit, OnDestroy {
  private readonly auth = inject(AuthApi);
  private readonly idle = inject(IdleService);
  private readonly role = inject(TokenStorage).payload()?.role;
  protected readonly me = signal<Me | null>(null);
  protected readonly nav = computed(() => (this.role === 'SUPER_ADMIN' ? ADMIN_NAV : MERCHANT_NAV));

  ngOnInit(): void {
    this.auth.me().subscribe({
      next: (me) => {
        this.me.set(me);
        this.idle.start(me.idleTimeoutMinutes);
      },
      error: () => this.me.set(null),
    });
  }

  ngOnDestroy(): void {
    this.idle.stop();
  }

  logout(): void {
    this.idle.stop();
    this.auth.logout('logout');
  }
}
