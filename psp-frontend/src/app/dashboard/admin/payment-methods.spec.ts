import { HttpErrorResponse, provideHttpClient } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { PaymentMethodView } from '../models';
import { AdminApi } from '../services/admin-api';
import { AdminPaymentMethods } from './payment-methods';

const CARD: PaymentMethodView = {
  code: 'CARD',
  name: 'Platna kartica',
  pluginType: 'INTERNAL',
  baseUrl: null,
  active: true,
  health: null,
};

describe('AdminPaymentMethods', () => {
  let api: AdminApi;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [AdminPaymentMethods],
      providers: [provideRouter([]), provideHttpClient()],
    }).compileComponents();
    api = TestBed.inject(AdminApi);
    vi.spyOn(api, 'paymentMethods').mockReturnValue(of([CARD]));
  });

  function render(): { element: HTMLElement; detect: () => void } {
    const fixture = TestBed.createComponent(AdminPaymentMethods);
    fixture.detectChanges();
    return { element: fixture.nativeElement as HTMLElement, detect: () => fixture.detectChanges() };
  }

  function switchOff(element: HTMLElement): HTMLInputElement {
    const toggle = element.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
    toggle.checked = false;
    toggle.dispatchEvent(new Event('change'));
    return toggle;
  }

  it('shows the message and the affected merchants on 409 and keeps the switch on', () => {
    const detail =
      'Način plaćanja ne može biti isključen jer bi neki klijenti ostali bez aktivnog načina plaćanja.';
    vi.spyOn(api, 'changePaymentMethodStatus').mockReturnValue(
      throwError(
        () =>
          new HttpErrorResponse({
            status: 409,
            error: {
              detail,
              affectedMerchants: [{ merchantCode: 'M-ABC12345', name: 'Web shop' }],
            },
          }),
      ),
    );
    const { element, detect } = render();

    const toggle = switchOff(element);
    detect();

    expect(element.querySelector('[role="alert"]')?.textContent).toContain(detail);
    expect(element.querySelector('#affected-merchants')?.textContent).toContain('M-ABC12345');
    expect(element.querySelector('#affected-merchants')?.textContent).toContain('Web shop');
    expect(toggle.checked).toBe(true);
  });

  it('shows no merchant list when the method is switched off', () => {
    vi.spyOn(api, 'changePaymentMethodStatus').mockReturnValue(of({ ...CARD, active: false }));
    const { element, detect } = render();

    switchOff(element);
    detect();

    expect(element.querySelector('#affected-merchants')).toBeNull();
    expect(element.querySelector('.alert-success')?.textContent).toContain('isključen');
  });
});
