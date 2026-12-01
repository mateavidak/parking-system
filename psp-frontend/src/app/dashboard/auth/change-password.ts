import { Component, inject, signal } from '@angular/core';
import { AbstractControl, FormBuilder, ReactiveFormsModule, ValidationErrors, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { problemMessages } from '../../core/problem';
import { AuthApi } from '../services/auth-api';
import { ErrorAlert } from '../shared/error-alert';
import { PASSWORD_HINT, passwordPolicyValidator } from '../shared/validators';

function sameAs(control: AbstractControl): ValidationErrors | null {
  const group = control.parent;
  return group && control.value !== group.get('newPassword')?.value ? { mismatch: true } : null;
}

@Component({
  selector: 'app-change-password',
  imports: [ReactiveFormsModule, ErrorAlert, RouterLink],
  template: `
    <main class="center-page">
      <section class="card narrow">
        <div class="brand">PSP · Dashboard</div>
        <h1>Promena lozinke</h1>
        <p class="muted">{{ hint }}</p>
        <app-error-alert [messages]="errors()" />

        <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
          <div class="field">
            <label for="current">Trenutna lozinka</label>
            <input id="current" type="password" formControlName="currentPassword" autocomplete="current-password" />
          </div>
          <div class="field">
            <label for="new">Nova lozinka</label>
            <input id="new" type="password" formControlName="newPassword" autocomplete="new-password" />
          </div>
          <div class="field">
            <label for="repeat">Potvrda nove lozinke</label>
            <input id="repeat" type="password" formControlName="repeat" autocomplete="new-password" />
            @if (form.controls.repeat.touched && form.controls.repeat.hasError('mismatch')) {
              <span class="error">Lozinke se ne poklapaju.</span>
            }
          </div>
          <button class="btn btn-primary btn-block" type="submit" [disabled]="loading()">
            {{ loading() ? 'Čuvanje…' : 'Sačuvaj' }}
          </button>
          <p class="text-center small"><a routerLink="/dashboard/login">Nazad na prijavu</a></p>
        </form>
      </section>
    </main>
  `,
})
export class ChangePassword {
  private readonly auth = inject(AuthApi);
  protected readonly hint = PASSWORD_HINT;
  protected readonly loading = signal(false);
  protected readonly errors = signal<string[]>([]);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    currentPassword: ['', Validators.required],
    newPassword: ['', [Validators.required, passwordPolicyValidator]],
    repeat: ['', [Validators.required, sameAs]],
  });

  submit(): void {
    this.form.controls.repeat.updateValueAndValidity();
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      this.errors.set(['Lozinka ne ispunjava pravila.']);
      return;
    }
    this.loading.set(true);
    this.errors.set([]);
    const { currentPassword, newPassword } = this.form.getRawValue();
    this.auth.changePassword(currentPassword, newPassword).subscribe({
      next: (response) => {
        this.loading.set(false);
        this.auth.continueWith(response);
      },
      error: (error) => {
        this.loading.set(false);
        this.errors.set(problemMessages(error));
      },
    });
  }
}
