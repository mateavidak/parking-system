import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../core/api.config';

export interface PaymentMethodOption {
  code: string;
  name: string;
}

/** What the customer pays for; the amount is shown only as text and never sent back. */
export interface CheckoutView {
  merchantName: string;
  merchantOrderId: string;
  amount: number;
  currency: string;
  expiresAt: string;
  status: string;
  selectedMethod: string | null;
  methods: PaymentMethodOption[];
}

/** Public checkout API of the PSP backend (protected by the one-time token in the link). */
@Injectable({ providedIn: 'root' })
export class CheckoutApi {
  private readonly http = inject(HttpClient);

  get(token: string): Observable<CheckoutView> {
    return this.http.get<CheckoutView>(`${API_BASE_URL}/checkout/${encodeURIComponent(token)}`);
  }

  selectMethod(token: string, methodCode: string): Observable<{ redirectUrl: string }> {
    return this.http.post<{ redirectUrl: string }>(
      `${API_BASE_URL}/checkout/${encodeURIComponent(token)}/method`,
      { methodCode },
    );
  }
}
