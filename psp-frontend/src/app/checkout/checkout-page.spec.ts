import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { of, throwError } from 'rxjs';
import { CheckoutApi, CheckoutView } from './checkout-api';
import { CheckoutPage } from './checkout-page';

const VIEW: CheckoutView = {
  merchantName: 'Parking sistem',
  merchantOrderId: '7d0f1f0e-6b1a-4a43-9a52-0b1f5d1c2a11',
  amount: 240,
  currency: 'RSD',
  expiresAt: new Date(Date.now() + 10 * 60_000).toISOString(),
  status: 'CREATED',
  selectedMethod: null,
  methods: [
    { code: 'CARD', name: 'Platna kartica' },
    { code: 'PAYPAL', name: 'PayPal' },
  ],
};

describe('CheckoutPage', () => {
  let api: CheckoutApi;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CheckoutPage],
      providers: [provideHttpClient()],
    }).compileComponents();
    api = TestBed.inject(CheckoutApi);
  });

  function render(): HTMLElement {
    const fixture = TestBed.createComponent(CheckoutPage);
    fixture.componentRef.setInput('token', 'test-token');
    fixture.detectChanges();
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  it('shows the amount as text and only the methods returned by the backend', () => {
    vi.spyOn(api, 'get').mockReturnValue(of(VIEW));
    const element = render();

    expect(element.querySelector('#merchant-name')?.textContent).toContain('Parking sistem');
    expect(element.querySelector('#amount')?.textContent).toContain('240.00 RSD');
    expect(element.querySelector('input[name="amount"]')).toBeNull();
    const methods = Array.from(element.querySelectorAll('.method')).map((m) =>
      m.textContent?.trim(),
    );
    expect(methods).toEqual(['Platna kartica', 'PayPal']);
    expect(element.querySelector<HTMLButtonElement>('#continue')?.disabled).toBe(true);
    expect(element.querySelector('#timer')).not.toBeNull();
  });

  it('shows the expired message for 410', () => {
    vi.spyOn(api, 'get').mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 410, error: { detail: 'x' } })),
    );
    const element = render();

    expect(element.querySelector('#error')?.textContent).toContain('Link za plaćanje je istekao');
    expect(element.querySelector('#continue')).toBeNull();
  });

  it('shows that the merchant is suspended', () => {
    vi.spyOn(api, 'get').mockReturnValue(
      throwError(
        () => new HttpErrorResponse({ status: 403, error: { code: 'MERCHANT_SUSPENDED' } }),
      ),
    );
    const element = render();

    expect(element.querySelector('#error')?.textContent).toContain(
      'Prodavac trenutno ne prima plaćanja.',
    );
    expect(element.querySelector('#continue')).toBeNull();
  });

  it('disables the button after the click and shows the 503 message', () => {
    vi.spyOn(api, 'get').mockReturnValue(of({ ...VIEW, methods: [VIEW.methods[0]] }));
    const select = vi
      .spyOn(api, 'selectMethod')
      .mockReturnValue(throwError(() => new HttpErrorResponse({ status: 503 })));
    const fixture = TestBed.createComponent(CheckoutPage);
    fixture.componentRef.setInput('token', 'test-token');
    fixture.detectChanges();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    element.querySelector<HTMLButtonElement>('#continue')!.click();
    fixture.detectChanges();

    expect(select).toHaveBeenCalledWith('test-token', 'CARD');
    expect(element.querySelector('#error')?.textContent).toContain(
      'Banka trenutno nije dostupna, pokušajte ponovo',
    );
    expect(element.querySelector<HTMLButtonElement>('#continue')?.disabled).toBe(false);
  });

  it('shows the server message for 422 and lets the customer choose again', () => {
    vi.spyOn(api, 'get').mockReturnValue(of({ ...VIEW, methods: [VIEW.methods[0]] }));
    vi.spyOn(api, 'selectMethod').mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 422,
            error: { detail: 'Izabrani način plaćanja nije podržan za valutu GBP.' },
          }),
      ),
    );
    const fixture = TestBed.createComponent(CheckoutPage);
    fixture.componentRef.setInput('token', 'test-token');
    fixture.detectChanges();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    element.querySelector<HTMLButtonElement>('#continue')!.click();
    fixture.detectChanges();

    expect(element.querySelector('#error')?.textContent).toContain(
      'Izabrani način plaćanja nije podržan za valutu GBP.',
    );
    expect(element.querySelector<HTMLButtonElement>('#continue')?.disabled).toBe(false);
  });

  it('shows the 502 message when the bank rejects the request', () => {
    vi.spyOn(api, 'get').mockReturnValue(of({ ...VIEW, methods: [VIEW.methods[0]] }));
    vi.spyOn(api, 'selectMethod').mockReturnValue(
      throwError(() => new HttpErrorResponse({ status: 502 })),
    );
    const fixture = TestBed.createComponent(CheckoutPage);
    fixture.componentRef.setInput('token', 'test-token');
    fixture.detectChanges();
    fixture.detectChanges();
    const element = fixture.nativeElement as HTMLElement;

    element.querySelector<HTMLButtonElement>('#continue')!.click();
    fixture.detectChanges();

    expect(element.querySelector('#error')?.textContent).toContain('Banka je odbila zahtev za plaćanje.');
  });

  it('shows an expired message when the timer runs out', () => {
    vi.spyOn(api, 'get').mockReturnValue(
      of({ ...VIEW, expiresAt: new Date(Date.now() - 1000).toISOString() }),
    );
    const element = render();

    expect(element.querySelector('#expired')?.textContent).toContain('Link za plaćanje je istekao');
    expect(element.querySelector<HTMLButtonElement>('#continue')?.disabled).toBe(true);
  });
});
