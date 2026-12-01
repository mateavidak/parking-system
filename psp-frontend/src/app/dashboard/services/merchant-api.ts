import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../core/api.config';
import {
  Credentials,
  MerchantPaymentMethod,
  MerchantSettings,
  Page,
  Transaction,
} from '../models';

/** Merchant API; the backend always takes the merchant from the token, never from the path. */
@Injectable({ providedIn: 'root' })
export class MerchantApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/merchant`;

  settings(): Observable<MerchantSettings> {
    return this.http.get<MerchantSettings>(`${this.base}/settings`);
  }

  updateSettings(body: {
    successUrl: string;
    failedUrl: string;
    errorUrl: string;
    webhookUrl: string;
  }): Observable<MerchantSettings> {
    return this.http.put<MerchantSettings>(`${this.base}/settings`, body);
  }

  paymentMethods(): Observable<MerchantPaymentMethod[]> {
    return this.http.get<MerchantPaymentMethod[]>(`${this.base}/payment-methods`);
  }

  updatePaymentMethod(
    code: string,
    body: { active: boolean; config?: Record<string, unknown> },
  ): Observable<MerchantPaymentMethod> {
    return this.http.put<MerchantPaymentMethod>(`${this.base}/payment-methods/${code}`, body);
  }

  rotateCredentials(): Observable<Credentials> {
    return this.http.post<Credentials>(`${this.base}/credentials/rotate`, {});
  }

  transactions(status: string, page: number, size: number): Observable<Page<Transaction>> {
    let params = new HttpParams().set('page', page).set('size', size);
    if (status) {
      params = params.set('status', status);
    }
    return this.http.get<Page<Transaction>>(`${this.base}/transactions`, { params });
  }
}
