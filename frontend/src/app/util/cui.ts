/**
 * The one place that decides how a CUI looks on screen.
 * The database keeps digits only; the RO prefix is shown only for VAT payers.
 */
export function afiseazaCui(cui: string, platitorTva: boolean): string {
  return platitorTva ? `RO${cui}` : cui;
}
