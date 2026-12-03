import { TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ApiService, authInterceptor } from './api.service';
import { environment } from '../environments/environment';
import { Component } from '@angular/core';
@Component({template:''}) class LoginStub {}

describe('Parking API', () => {
  let api: ApiService; let http: HttpTestingController;
  beforeEach(() => { sessionStorage.clear(); TestBed.configureTestingModule({providers:[provideRouter([{path:'prijava',component:LoginStub}]),provideHttpClient(withInterceptors([authInterceptor])),provideHttpClientTesting()]}); api=TestBed.inject(ApiService); http=TestBed.inject(HttpTestingController); });
  afterEach(() => { http.verify(); sessionStorage.clear(); });
  it('saves authentication and attaches bearer token only to protected requests', () => {
    api.login('ana@example.test','long-password').subscribe();
    const login=http.expectOne(`${environment.apiBaseUrl}/auth/login`); expect(login.request.headers.has('Authorization')).toBe(false); login.flush({token:'test-token'});
    api.vehicles().subscribe(); const vehicles=http.expectOne(`${environment.apiBaseUrl}/vehicles`);
    expect(vehicles.request.headers.get('Authorization')).toBe('Bearer test-token'); vehicles.flush([]);
  });
  it('sends the chosen vehicle and duration to backend for calculation', () => {
    const request={vehicleId:'vehicle',zoneId:'zone',locationId:null,durationMinutes:60}; let amount=0;
    api.quote(request).subscribe(result=>amount=result.amount);
    const call=http.expectOne(`${environment.apiBaseUrl}/parking/quotes`); expect(call.request.body).toEqual(request); call.flush({amount:120,currency:'RSD',durationMinutes:60}); expect(amount).toBe(120);
  });
  it('clears authentication on logout', () => { api.token.set('token'); sessionStorage.setItem('parking_token','token'); api.logout(); expect(api.token()).toBeNull(); expect(sessionStorage.getItem('parking_token')).toBeNull(); });
});
