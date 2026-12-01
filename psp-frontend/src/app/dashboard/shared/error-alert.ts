import { Component, input } from '@angular/core';

/** Backend error messages (ProblemDetail detail and field errors). */
@Component({
  selector: 'app-error-alert',
  template: `
    @if (messages().length) {
      <div class="alert alert-error" role="alert">
        @if (messages().length === 1) {
          {{ messages()[0] }}
        } @else {
          <ul>
            @for (message of messages(); track $index) {
              <li>{{ message }}</li>
            }
          </ul>
        }
      </div>
    }
  `,
})
export class ErrorAlert {
  readonly messages = input<string[]>([]);
}
