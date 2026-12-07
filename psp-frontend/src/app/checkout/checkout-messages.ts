import { HttpErrorResponse } from '@angular/common/http';

/** Customer-facing messages per HTTP status of the checkout API. */
export const CHECKOUT_MESSAGES: Record<number, string> = {
  404: 'Nepoznat link za plaćanje',
  410: 'Link za plaćanje je istekao',
  409: 'Plaćanje je već obrađeno ili započeto',
  501: 'Ovaj način plaćanja još nije dostupan',
  502: 'Banka je odbila zahtev za plaćanje.',
  503: 'Banka trenutno nije dostupna, pokušajte ponovo',
};

/** Messages per ProblemDetail code, for errors that the HTTP status alone does not explain. */
export const CHECKOUT_CODE_MESSAGES: Record<string, string> = {
  MERCHANT_SUSPENDED: 'Prodavac trenutno ne prima plaćanja.',
};

export function checkoutMessage(error: unknown): string {
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return 'Server nije dostupan. Proverite vezu i pokušajte ponovo.';
    }
    const { detail, code } = (error.error ?? {}) as { detail?: string; code?: string };
    if (code && CHECKOUT_CODE_MESSAGES[code]) {
      return CHECKOUT_CODE_MESSAGES[code];
    }
    // 422: the server names the reason (e.g. the currency is not supported).
    if (error.status === 422) {
      return detail || 'Izabrani način plaćanja nije podržan za ovo plaćanje.';
    }
    const known = CHECKOUT_MESSAGES[error.status];
    if (known) {
      return known;
    }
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
