import { Injectable, inject, signal } from '@angular/core';
import { HttpClient, HttpInterceptorFn } from '@angular/common/http';
import { Router, CanActivateFn } from '@angular/router';
import { catchError, tap, throwError } from 'rxjs';
import { environment } from '../environments/environment';

export interface Vehicle { id: string; plateNumber: string }
export interface Tariff { pricePerHour: number; currency: string; validFrom: string; validTo: string }
export interface Zone { id: string; code: string; name: string; description: string | null; currency: string; rule: { minimumMinutes: number; maximumMinutes: number; billingUnitMinutes: number; chargingStart: string; chargingEnd: string; chargingDays: string; extensionAllowed: boolean; maxExtensions: number }; tariffs: Tariff[] }
export interface Location { id: string; name: string; address: string | null }
export interface Quote { amount: number; currency: string; durationMinutes: number }
export interface Order { id: string; merchantOrderId: string; status: string; sessionId: string | null; manualReviewRequired: boolean }
export interface Session { id: string; plateNumber: string; zone: string; location: string | null; startTime: string; endTime: string; status: string; amount: number; currency: string }
export interface History { id: string; plateNumber: string; zone: string; location: string | null; createdAt: string; durationMinutes: number; amount: number; currency: string; status: string; paymentMethod: string | null; manualReviewRequired: boolean; sessionId: string | null; startTime: string | null; endTime: string | null; sessionStatus: string | null }

@Injectable({ providedIn: 'root' })
export class ApiService {
  private http = inject(HttpClient);
  private router = inject(Router);
  readonly token = signal(sessionStorage.getItem('parking_token'));
  login(email: string, password: string) { return this.http.post<{token: string}>(`${environment.apiBaseUrl}/auth/login`, {email,password}).pipe(tap(value => { sessionStorage.setItem('parking_token', value.token); this.token.set(value.token); })); }
  register(data: {firstName: string; lastName: string; email: string; password: string}) { return this.http.post(`${environment.apiBaseUrl}/auth/register`,data); }
  logout() { sessionStorage.removeItem('parking_token'); this.token.set(null); void this.router.navigateByUrl('/prijava'); }
  vehicles() { return this.http.get<Vehicle[]>(`${environment.apiBaseUrl}/vehicles`); }
  addVehicle(plateNumber: string) { return this.http.post<Vehicle>(`${environment.apiBaseUrl}/vehicles`,{plateNumber}); }
  zones() { return this.http.get<Zone[]>(`${environment.apiBaseUrl}/zones`); }
  locations(zone: string) { return this.http.get<Location[]>(`${environment.apiBaseUrl}/zones/${zone}/locations`); }
  quote(data: {vehicleId: string; zoneId: string; locationId: string | null; durationMinutes: number}) { return this.http.post<Quote>(`${environment.apiBaseUrl}/parking/quotes`,data); }
  createOrder(data: object) { return this.http.post<Order>(`${environment.apiBaseUrl}/parking/orders`,data); }
  pay(id: string) { return this.http.post<{paymentUrl:string; expiresAt:string}>(`${environment.apiBaseUrl}/parking/orders/${id}/payment`,{}); }
  order(id: string) { return this.http.get<Order>(`${environment.apiBaseUrl}/parking/orders/${id}`); }
  orderByMerchant(id: string) { return this.http.get<Order>(`${environment.apiBaseUrl}/parking/orders/by-merchant/${id}`); }
  sessions() { return this.http.get<Session[]>(`${environment.apiBaseUrl}/parking/sessions/active`); }
  history() { return this.http.get<History[]>(`${environment.apiBaseUrl}/parking/history`); }
}

export const authInterceptor: HttpInterceptorFn = (request,next) => {
  const auth=inject(ApiService); const token=auth.token();
  const isLogin=request.url.endsWith('/auth/login') || request.url.endsWith('/auth/register');
  const outgoing=token && !isLogin && request.url.startsWith(environment.apiBaseUrl) ? request.clone({setHeaders:{Authorization:`Bearer ${token}`}}) : request;
  return next(outgoing).pipe(catchError(error => { if(error.status===401 && token && !isLogin) auth.logout(); return throwError(() => error); }));
};
export const authGuard: CanActivateFn = () => inject(ApiService).token() ? true : inject(Router).parseUrl('/prijava');
