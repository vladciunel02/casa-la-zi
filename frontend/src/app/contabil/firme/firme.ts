import { Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { citesteEroareApi } from '../../api/eroare-api';
import { Firma } from '../../api/firme.model';
import { FirmeService } from '../../api/firme.service';
import { afiseazaCui } from '../../util/cui';
import { CautareFirmaInput } from '../cautare-firma-input/cautare-firma-input';
import { AdaugaFirmaDialog } from './adauga-firma-dialog/adauga-firma-dialog';

type ModAfisare = 'grila' | 'lista';
type StareLista = 'se-incarca' | 'gata' | 'eroare';

@Component({
  imports: [AdaugaFirmaDialog, CautareFirmaInput, RouterLink],
  selector: 'app-firme',
  styles: ``,
  templateUrl: './firme.html',
})
export class Firme {
  private readonly firmeService = inject(FirmeService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly afiseazaCui = afiseazaCui;

  protected readonly termen = signal('');
  protected readonly modAfisare = signal<ModAfisare>('grila');
  protected readonly firme = signal<Firma[]>([]);
  protected readonly stare = signal<StareLista>('se-incarca');
  protected readonly mesajEroare = signal('');
  /** The dialog exists only while open, so each opening starts with an empty form. */
  protected readonly dialogAdaugareDeschis = signal(false);

  /** "1 firmă", "8 firme", "20 de firme": the count of every active company, not of the search. */
  protected readonly etichetaNumar = computed(() => {
    const numar = this.firme().length;
    if (numar === 1) {
      return '1 firmă';
    }
    const restSuta = numar % 100;
    return restSuta >= 20 || (numar > 0 && restSuta === 0) ? `${numar} de firme` : `${numar} firme`;
  });

  /** Matches the name or the CUI exactly as it is shown, ignoring case and diacritics. */
  protected readonly firmeFiltrate = computed(() => {
    const cautat = normalizeazaText(this.termen());
    if (!cautat) {
      return this.firme();
    }
    return this.firme().filter(
      (firma) =>
        normalizeazaText(firma.denumire).includes(cautat) ||
        normalizeazaText(afiseazaCui(firma.cui, firma.platitorTva)).includes(cautat),
    );
  });

  constructor() {
    this.incarca();
  }

  protected incarca(): void {
    this.stare.set('se-incarca');
    this.firmeService
      .lista()
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (firme) => {
          this.firme.set(firme);
          this.stare.set('gata');
        },
        error: (eroare: unknown) => {
          this.mesajEroare.set(citesteEroareApi(eroare).mesaj);
          this.stare.set('eroare');
        },
      });
  }

  /** Keeps the backend's order: by name. */
  protected adaugaInLista(firma: Firma): void {
    this.firme.update((firme) =>
      [...firme, firma].sort((a, b) => a.denumire.localeCompare(b.denumire, 'ro')),
    );
  }

  /** The whole table row opens the company; the link inside it stays the keyboard target. */
  protected deschide(firma: Firma): void {
    this.router.navigate(['/contabil/firme', firma.id]);
  }
}

/** Lowercases and strips diacritics, so "brutaria" finds "Brutăria". */
function normalizeazaText(text: string): string {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase().trim();
}
