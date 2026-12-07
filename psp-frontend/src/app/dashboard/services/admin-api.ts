import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { API_BASE_URL } from '../../core/api.config';
import {
  AuditLogEntry,
  CreateMerchantResponse,
  MerchantStatus,
  MerchantSummary,
  Page,
  PaymentMethodView,
  ResetPasswordResponse,
} from '../models';

export interface AuditLogFilter {
  from?: string;
  to?: string;
  actor?: string;
  action?: string;
  outcome?: string;
  page: number;
  size: number;
}

@Injectable({ providedIn: 'root' })
export class AdminApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE_URL}/admin`;

  merchants(): Observable<MerchantSummary[]> {
    return this.http.get<MerchantSummary[]>(`${this.base}/merchants`);
  }

  createMerchant(body: {
    name: string;
    adminUsername: string;
    adminEmail: string;
  }): Observable<CreateMerchantResponse> {
    return this.http.post<CreateMerchantResponse>(`${this.base}/merchants`, body);
  }

  changeMerchantStatus(id: string, status: MerchantStatus): Observable<MerchantSummary> {
    return this.http.patch<MerchantSummary>(`${this.base}/merchants/${id}/status`, { status });
  }

  resetAdminPassword(id: string): Observable<ResetPasswordResponse> {
    return this.http.post<ResetPasswordResponse>(
      `${this.base}/merchants/${id}/admin/reset-password`,
      {},
    );
  }

  resetAdminMfa(id: string): Observable<void> {
    return this.http.post<void>(`${this.base}/merchants/${id}/admin/reset-mfa`, {});
  }

  paymentMethods(): Observable<PaymentMethodView[]> {
    return this.http.get<PaymentMethodView[]>(`${this.base}/payment-methods`);
  }

  createPaymentMethod(body: {
    code: string;
    name: string;
    baseUrl: string;
  }): Observable<PaymentMethodView> {
    return this.http.post<PaymentMethodView>(`${this.base}/payment-methods`, body);
  }

  updatePaymentMethod(
    code: string,
    body: { name: string; baseUrl: string | null },
  ): Observable<PaymentMethodView> {
    return this.http.put<PaymentMethodView>(`${this.base}/payment-methods/${code}`, body);
  }

  changePaymentMethodStatus(code: string, active: boolean): Observable<PaymentMethodView> {
    return this.http.patch<PaymentMethodView>(`${this.base}/payment-methods/${code}/status`, {
      active,
    });
  }

  auditLogs(filter: AuditLogFilter): Observable<Page<AuditLogEntry>> {
    let params = new HttpParams().set('page', filter.page).set('size', filter.size);
    for (const key of ['from', 'to', 'actor', 'action', 'outcome'] as const) {
      const value = filter[key];
      if (value) {
        params = params.set(key, value);
      }
    }
    return this.http.get<Page<AuditLogEntry>>(`${this.base}/audit-logs`, { params });
  }
}
