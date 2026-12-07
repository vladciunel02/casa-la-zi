/**
 * The one place that decides how a CUI looks on screen.
 * The database keeps digits only; the RO prefix is shown only for VAT payers.
 */
export function afiseazaCui(cui: string, platitorTva: boolean): string {
  return platitorTva ? `RO${cui}` : cui;
}

const CHEIE_CONTROL = '753217532';

/** Mirrors CuiUtil.normalizeaza in the backend: drops every space and an optional RO prefix. */
export function normalizeazaCui(text: string): string {
  const faraSpatii = text.replace(/\s+/g, '');
  return /^ro/i.test(faraSpatii) ? faraSpatii.slice(2) : faraSpatii;
}

/**
 * Mirrors CuiUtil.problema in the backend, with the same messages.
 * Takes a normalized CUI and returns null when it is valid.
 */
export function problemaCui(cui: string): string | null {
  if (cui === '') {
    return 'CUI-ul e obligatoriu.';
  }
  if (!/^[1-9][0-9]{1,9}$/.test(cui)) {
    return 'CUI-ul trebuie să aibă între 2 și 10 cifre și să nu înceapă cu 0.';
  }
  if (!areCifraDeControlValida(cui)) {
    return 'CUI-ul nu e valid: cifra de control nu se potrivește.';
  }
  return null;
}

function areCifraDeControlValida(cui: string): boolean {
  const corp = cui.slice(0, -1);
  // The key is right-aligned: missing digits on the left count as zeros.
  const cheie = CHEIE_CONTROL.slice(CHEIE_CONTROL.length - corp.length);
  let suma = 0;
  for (let i = 0; i < corp.length; i++) {
    suma += Number(corp[i]) * Number(cheie[i]);
  }
  // A result of 10 becomes 0.
  const cifraCalculata = ((suma * 10) % 11) % 10;
  return cifraCalculata === Number(cui[cui.length - 1]);
}
