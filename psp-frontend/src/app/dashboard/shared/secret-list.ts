import { Component, input } from '@angular/core';
import { CopyButton } from './copy-button';

export interface SecretEntry {
  label: string;
  value: string;
}

/** One-time display of secret values with copy buttons. */
@Component({
  selector: 'app-secret-list',
  imports: [CopyButton],
  template: `
    <div class="alert alert-warning">Sačuvajte ove podatke. Neće biti ponovo prikazani.</div>
    <div class="secret-list">
      @for (entry of entries(); track entry.label) {
        <div class="secret-item">
          <div>
            <div class="label">{{ entry.label }}</div>
            <code>{{ entry.value }}</code>
          </div>
          <app-copy-button [value]="entry.value" />
        </div>
      }
    </div>
  `,
})
export class SecretList {
  readonly entries = input.required<SecretEntry[]>();
}
