import { HttpErrorResponse } from '@angular/common/http';

/** RFC 7807 response of the PSP backend. */
export interface ProblemDetail {
  status?: number;
  detail?: string;
  errors?: { field?: string | null; message: string }[];
}

/** Error messages from the backend; they are always shown to the user. */
export function problemMessages(error: unknown): string[] {
  if (!(error instanceof HttpErrorResponse)) {
    return ['Došlo je do neočekivane greške.'];
  }
  if (error.status === 0) {
    return ['Server nije dostupan. Proverite vezu i pokušajte ponovo.'];
  }
  const problem = (error.error ?? {}) as ProblemDetail;
  const messages: string[] = [];
  if (problem.detail) {
    messages.push(problem.detail);
  }
  for (const item of problem.errors ?? []) {
    messages.push(item.message);
  }
  return messages.length ? messages : [`Greška ${error.status}.`];
}
