import { HttpErrorResponse } from '@angular/common/http';

/** A backend error, ready to show. */
export interface EroareApi {
  /** The general message, in Romanian. */
  mesaj: string;
  /** Messages per field (for example cui, denumire); empty when there are none. */
  erori: Record<string, string>;
}

/** Shown when the response is not a ProblemDetail: no network, backend down, HTML from the proxy. */
export const MESAJ_EROARE_GENERICA =
  'Nu am putut comunica cu serverul. Verifică conexiunea și încearcă din nou.';

/**
 * Turns an HTTP error into { mesaj, erori }.
 * The backend answers with a ProblemDetail: `detail` is safe to show, and on 400 `erori` holds
 * the messages per field.
 */
export function citesteEroareApi(eroare: unknown): EroareApi {
  const corp: unknown = eroare instanceof HttpErrorResponse ? eroare.error : null;
  if (!esteObiect(corp) || typeof corp['detail'] !== 'string' || corp['detail'] === '') {
    return { mesaj: MESAJ_EROARE_GENERICA, erori: {} };
  }
  return { mesaj: corp['detail'], erori: citesteErori(corp['erori']) };
}

function citesteErori(valoare: unknown): Record<string, string> {
  const erori: Record<string, string> = {};
  if (!esteObiect(valoare)) {
    return erori;
  }
  // Keep only text messages, so an object or null never reaches the screen.
  for (const [camp, mesaj] of Object.entries(valoare)) {
    if (typeof mesaj === 'string') {
      erori[camp] = mesaj;
    }
  }
  return erori;
}

function esteObiect(valoare: unknown): valoare is Record<string, unknown> {
  return typeof valoare === 'object' && valoare !== null && !Array.isArray(valoare);
}
