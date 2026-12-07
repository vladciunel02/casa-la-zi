import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AnafFirma, Firma, FirmaRequest } from './firme.model';

/**
 * One method per company endpoint.
 * URLs are relative: during development, proxy.conf.json forwards /api to the backend.
 */
@Injectable({ providedIn: 'root' })
export class FirmeService {
  private readonly http = inject(HttpClient);

  /** The cabinet's active companies, sorted by name. */
  lista(): Observable<Firma[]> {
    return this.http.get<Firma[]>('/api/firme');
  }

  /** 404 when the company does not exist or is archived. */
  detalii(id: string): Observable<Firma> {
    return this.http.get<Firma>(`/api/firme/${encodeURIComponent(id)}`);
  }

  adauga(cerere: FirmaRequest): Observable<Firma> {
    return this.http.post<Firma>('/api/firme', cerere);
  }

  editeaza(id: string, cerere: FirmaRequest): Observable<Firma> {
    return this.http.put<Firma>(`/api/firme/${encodeURIComponent(id)}`, cerere);
  }

  /** Answers 204, with no body. */
  arhiveaza(id: string): Observable<void> {
    return this.http.post<void>(`/api/firme/${encodeURIComponent(id)}/arhivare`, null);
  }

  /** Checks the format (400) and duplicates (409) before asking ANAF (404, 503). */
  cautaInAnaf(cui: string): Observable<AnafFirma> {
    return this.http.get<AnafFirma>(`/api/anaf/${encodeURIComponent(cui)}`);
  }
}
