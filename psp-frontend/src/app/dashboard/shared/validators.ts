import { AbstractControl, ValidationErrors, ValidatorFn } from '@angular/forms';

/** Client-side help only; the backend PasswordPolicy is authoritative. */
export const PASSWORD_HINT = 'Najmanje 12 karaktera, veliko i malo slovo, cifra i specijalni znak.';

export const passwordPolicyValidator: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const value = String(control.value ?? '');
  const valid =
    value.length >= 12 &&
    /\p{Lu}/u.test(value) &&
    /\p{Ll}/u.test(value) &&
    /\d/.test(value) &&
    /[^\p{L}\p{N}]/u.test(value) &&
    !/\s/.test(value);
  return valid ? null : { passwordPolicy: true };
};

export const httpsUrlValidator: ValidatorFn = (control: AbstractControl): ValidationErrors | null => {
  const value = String(control.value ?? '').trim();
  if (!value) {
    return null;
  }
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && url.hostname ? null : { httpsUrl: true };
  } catch {
    return { httpsUrl: true };
  }
};

export const SIX_DIGITS = /^\d{6}$/;
