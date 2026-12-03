import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { Page } from './page';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { ActivatedRoute, convertToParamMap } from '@angular/router';
import { environment } from '../environments/environment';

describe('Parking forms and remaining time', () => {
  let page: Page;
  beforeEach(() => {
    TestBed.configureTestingModule({imports:[Page],providers:[provideHttpClient(),provideRouter([])]});
    page=TestBed.createComponent(Page).componentInstance;
  });
  it('requires valid registration and a twelve character password', () => {
    page.registerForm.setValue({firstName:'Ana',lastName:'Test',email:'invalid',password:'short'});
    expect(page.registerForm.invalid).toBe(true);
    page.registerForm.setValue({firstName:'Ana',lastName:'Test',email:'ana@example.test',password:'long-password-123'});
    expect(page.registerForm.valid).toBe(true);
  });
  it('requires email and password for login', () => {
    expect(page.loginForm.invalid).toBe(true);
    page.loginForm.setValue({email:'ana@example.test',password:'long-password-123'});
    expect(page.loginForm.valid).toBe(true);
  });
  it('calculates remaining time without an HTTP request and clamps expired sessions', () => {
    page.now=Date.parse('2026-12-01T10:00:00Z');
    expect(page.countdown('2026-12-01T11:02:03Z')).toBe('01:02:03');
    expect(page.countdown('2026-12-01T09:59:59Z')).toBe('00:00:00');
  });
});

describe('Payment return', () => {
  let http: HttpTestingController;
  beforeEach(() => {
    TestBed.configureTestingModule({imports:[Page],providers:[provideHttpClient(),provideHttpClientTesting(),provideRouter([]),
      {provide:ActivatedRoute,useValue:{snapshot:{data:{page:'rezultat'},queryParamMap:convertToParamMap({merchantOrderId:'order-123'})}}}]});
    http=TestBed.inject(HttpTestingController);
  });
  afterEach(()=>http.verify());
  it('uses backend status before showing active parking', () => {
    const fixture=TestBed.createComponent(Page); fixture.detectChanges();
    http.expectOne(`${environment.apiBaseUrl}/parking/orders/by-merchant/order-123`).flush({id:'internal',merchantOrderId:'order-123',status:'PAID',sessionId:'session',manualReviewRequired:false});
    fixture.detectChanges(); expect(fixture.nativeElement.textContent).toContain('Parking je aktiviran'); fixture.destroy();
  });
  it('shows an error if the backend cannot confirm the result', () => {
    const fixture=TestBed.createComponent(Page); fixture.detectChanges();
    http.expectOne(`${environment.apiBaseUrl}/parking/orders/by-merchant/order-123`).flush({detail:'Potvrda nije dostupna'}, {status:503,statusText:'Unavailable'});
    fixture.detectChanges(); expect(fixture.nativeElement.textContent).toContain('Potvrda nije dostupna'); fixture.destroy();
  });
});

describe('Zone display', () => {
  it('renders Serbian days, short times, duration and monetary values from the API', () => {
    TestBed.configureTestingModule({imports:[Page],providers:[provideHttpClient(),provideHttpClientTesting(),provideRouter([]),
      {provide:ActivatedRoute,useValue:{snapshot:{data:{page:'zone'},queryParamMap:convertToParamMap({})}}}]});
    const http=TestBed.inject(HttpTestingController);
    const fixture=TestBed.createComponent(Page); fixture.detectChanges();
    http.expectOne(`${environment.apiBaseUrl}/zones`).flush([{
      id:'zone',code:'ZONA_0',name:'Ekstra zona',description:null,currency:'RSD',
      rule:{minimumMinutes:60,maximumMinutes:60,billingUnitMinutes:60,chargingStart:'07:00:00',chargingEnd:'21:00:00',chargingDays:'MON-SAT',extensionAllowed:false,maxExtensions:0},
      tariffs:[{pricePerHour:120,currency:'RSD',validFrom:'07:00:00',validTo:'21:00:00'}]
    }]);
    fixture.detectChanges();
    const text=fixture.nativeElement.textContent as string;
    expect(text).toContain('Ponedeljak–subota');
    expect(text).toContain('07:00–21:00');
    expect(text).toContain('60 min');
    expect(text).toContain('120,00');
    expect(text).not.toContain('MON-SAT');
    expect(text).not.toContain('60–60');
    fixture.destroy(); http.verify();
  });
});
