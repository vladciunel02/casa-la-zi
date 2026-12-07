import { HttpErrorResponse } from '@angular/common/http';
import { MESAJ_EROARE_GENERICA, citesteEroareApi } from './eroare-api';

describe('citesteEroareApi', () => {
  it('reads detail and the field errors of a 400 ProblemDetail', () => {
    const eroare = new HttpErrorResponse({
      status: 400,
      error: {
        status: 400,
        detail: 'Datele firmei nu sunt complete.',
        erori: { denumire: 'Denumirea e obligatorie.', adresa: 'Adresa e obligatorie.' },
      },
    });

    expect(citesteEroareApi(eroare)).toEqual({
      mesaj: 'Datele firmei nu sunt complete.',
      erori: { denumire: 'Denumirea e obligatorie.', adresa: 'Adresa e obligatorie.' },
    });
  });

  it('returns no field errors when the ProblemDetail has none', () => {
    const eroare = new HttpErrorResponse({
      status: 409,
      error: { status: 409, detail: 'Firma cu CUI-ul 14399840 există deja în cabinetul tău.' },
    });

    expect(citesteEroareApi(eroare)).toEqual({
      mesaj: 'Firma cu CUI-ul 14399840 există deja în cabinetul tău.',
      erori: {},
    });
  });

  it('drops field errors that are not text', () => {
    const eroare = new HttpErrorResponse({
      status: 400,
      error: {
        detail: 'Datele firmei nu sunt complete.',
        erori: { cui: 'CUI-ul e obligatoriu.', x: 3, y: null },
      },
    });

    expect(citesteEroareApi(eroare).erori).toEqual({ cui: 'CUI-ul e obligatoriu.' });
  });

  it('falls back to the generic message on a network error', () => {
    const eroare = new HttpErrorResponse({ status: 0, error: new ProgressEvent('error') });

    expect(citesteEroareApi(eroare)).toEqual({ mesaj: MESAJ_EROARE_GENERICA, erori: {} });
  });

  it('falls back to the generic message when the body is not JSON', () => {
    const eroare = new HttpErrorResponse({ status: 502, error: '<html>Bad Gateway</html>' });

    expect(citesteEroareApi(eroare)).toEqual({ mesaj: MESAJ_EROARE_GENERICA, erori: {} });
  });

  it('falls back to the generic message when detail is missing', () => {
    const eroare = new HttpErrorResponse({ status: 500, error: { status: 500 } });

    expect(citesteEroareApi(eroare)).toEqual({ mesaj: MESAJ_EROARE_GENERICA, erori: {} });
  });

  it('falls back to the generic message for something that is not an HTTP error', () => {
    expect(citesteEroareApi(new Error('boom'))).toEqual({
      mesaj: MESAJ_EROARE_GENERICA,
      erori: {},
    });
  });
});
