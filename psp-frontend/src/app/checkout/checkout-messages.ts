import { HttpErrorResponse } from '@angular/common/http';

/** Customer-facing messages per HTTP status of the checkout API. */
export const CHECKOUT_MESSAGES: Record<number, string> = {
  404: 'Nepoznat link za plaćanje',
  410: 'Link za plaćanje je istekao',
  409: 'Plaćanje je već obrađeno ili započeto',
  501: 'Ovaj način plaćanja još nije dostupan',
  503: 'Banka trenutno nije dostupna, pokušajte ponovo',
};

export function checkoutMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return 'Server nije dostupan. Proverite vezu i pokušajte ponovo.';
    }
    const known = CHECKOUT_MESSAGES[error.status];
    if (known) {
      return known;
    }
    const detail = (error.error as { detail?: string } | null)?.detail;
    if (error.status === 400 && detail) {
      return detail;
    }
  }
  return 'Došlo je do greške pri plaćanju. Pokušajte ponovo.';
}

/** After these errors the customer cannot continue on this link. */
export function isTerminal(error: unknown): boolean {
  return error instanceof HttpErrorResponse && [404, 409, 410].includes(error.status);
}
