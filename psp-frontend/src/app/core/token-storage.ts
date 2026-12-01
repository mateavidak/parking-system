import { Injectable } from '@angular/core';

export const TOKEN_KEY = 'psp_access_token';

export type TokenScope = 'FULL' | 'PASSWORD_CHANGE' | 'MFA_SETUP' | 'MFA_PENDING';
export type UserRole = 'SUPER_ADMIN' | 'MERCHANT_ADMIN';

/** JWT payload, decoded only for navigation; the backend verifies the signature. */
export interface TokenPayload {
  sub: string;
  role: UserRole;
  scope: TokenScope;
  merchantId?: string;
  exp: number;
}

/** The token is kept only in sessionStorage (cleared with the tab), never in localStorage. */
@Injectable({ providedIn: 'root' })
export class TokenStorage {
  get(): string | null {
    return sessionStorage.getItem(TOKEN_KEY);
  }

  set(token: string): void {
    sessionStorage.setItem(TOKEN_KEY, token);
  }

  clear(): void {
    sessionStorage.removeItem(TOKEN_KEY);
  }

  /** Payload of a non-expired token, or null. */
  payload(): TokenPayload | null {
    const token = this.get();
    if (!token) {
      return null;
    }
    const payload = decodePayload(token);
    if (!payload || payload.exp * 1000 <= Date.now()) {
      return null;
    }
    return payload;
  }
}

export function decodePayload(token: string): TokenPayload | null {
  try {
    const part = token.split('.')[1];
    const base64 = part.replace(/-/g, '+').replace(/_/g, '/');
    const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
    const json = decodeURIComponent(
      Array.from(atob(padded), (c) => '%' + c.charCodeAt(0).toString(16).padStart(2, '0')).join(''),
    );
    return JSON.parse(json) as TokenPayload;
  } catch {
    return null;
  }
}
