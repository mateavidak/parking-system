import { Component, input, signal } from '@angular/core';

@Component({
  selector: 'app-copy-button',
  template: `
    <button type="button" class="btn btn-outline btn-sm" (click)="copy()">
      {{ copied() ? 'Kopirano ✓' : 'Kopiraj' }}
    </button>
  `,
})
export class CopyButton {
  readonly value = input.required<string>();
  protected readonly copied = signal(false);

  async copy(): Promise<void> {
    try {
      await navigator.clipboard.writeText(this.value());
      this.copied.set(true);
      setTimeout(() => this.copied.set(false), 2000);
    } catch {
      this.copied.set(false);
    }
  }
}
