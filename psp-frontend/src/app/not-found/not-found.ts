import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

@Component({
  selector: 'app-not-found',
  imports: [RouterLink],
  template: `
    <main class="center-page">
      <section class="card narrow text-center">
        <p class="big-code">404</p>
        <h1>Stranica nije pronađena</h1>
        <p class="muted">Adresa koju ste otvorili ne postoji.</p>
        <a class="btn btn-primary" routerLink="/dashboard">Nazad na početnu</a>
      </section>
    </main>
  `,
})
export class NotFound {}
