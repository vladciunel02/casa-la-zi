import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { citesteEroareApi } from '../../../api/eroare-api';
import { Firma } from '../../../api/firme.model';
import { FirmeService } from '../../../api/firme.service';
import { afiseazaCui } from '../../../util/cui';
import { PlatitorTvaSwitch } from '../../platitor-tva-switch/platitor-tva-switch';

/** The fields the design lets the accountant edit. The name (denumire) is not one of them. */
type CampEditabil = 'cui' | 'nrRegCom' | 'adresa';

const CAMPURI_AFISATE = ['cui', 'nrRegCom', 'adresa'];

/**
 * The side column of the company page: "Date firmă" with view and edit modes, and archiving.
 * It saves through FirmeService and tells the page what changed.
 */
@Component({
  imports: [PlatitorTvaSwitch],
  selector: 'app-date-firma',
  styles: ``,
  templateUrl: './date-firma.html',
})
export class DateFirma {
  private readonly firmeService = inject(FirmeService);
  private readonly destroyRef = inject(DestroyRef);

  readonly firma = input.required<Firma>();
  /** The company as the backend saved it after editing. */
  readonly actualizata = output<Firma>();
  /** The company was archived and is no longer in the active list. */
  readonly arhivata = output<void>();

  protected readonly cuiAfisat = computed(() =>
    afiseazaCui(this.firma().cui, this.firma().platitorTva),
  );

  protected readonly editare = signal(false);
  protected readonly cui = signal('');
  protected readonly nrRegCom = signal('');
  protected readonly adresa = signal('');
  protected readonly platitorTva = signal(false);
  protected readonly seSalveaza = signal(false);
  /** Field messages from the backend's `erori`, keyed like FirmaRequest. */
  protected readonly eroriCampuri = signal<Record<string, string>>({});
  /** The general save error, shown only when no field can carry it. */
  protected readonly mesajSalvare = signal('');

  protected readonly seArhiveaza = signal(false);
  protected readonly mesajArhivare = signal('');

  protected incepeEditarea(): void {
    const firma = this.firma();
    // As in the design, the CUI field starts with the CUI as it is displayed.
    this.cui.set(afiseazaCui(firma.cui, firma.platitorTva));
    this.nrRegCom.set(firma.nrRegCom);
    this.adresa.set(firma.adresa);
    this.platitorTva.set(firma.platitorTva);
    this.eroriCampuri.set({});
    this.mesajSalvare.set('');
    this.editare.set(true);
  }

  protected renunta(): void {
    this.editare.set(false);
  }

  protected editeaza(camp: CampEditabil, valoare: string): void {
    this[camp].set(valoare);
    if (this.eroriCampuri()[camp]) {
      const erori = { ...this.eroriCampuri() };
      delete erori[camp];
      this.eroriCampuri.set(erori);
    }
    this.mesajSalvare.set('');
  }

  protected salveaza(event: Event): void {
    // Without FormsModule the browser would submit the form and reload the page.
    event.preventDefault();
    if (this.seSalveaza()) {
      return;
    }
    const firma = this.firma();
    this.seSalveaza.set(true);
    this.eroriCampuri.set({});
    this.mesajSalvare.set('');
    this.firmeService
      .editeaza(firma.id, {
        cui: this.cui(),
        // PUT needs every field; the name is not editable here, so it goes back unchanged.
        denumire: firma.denumire,
        nrRegCom: this.nrRegCom(),
        adresa: this.adresa(),
        platitorTva: this.platitorTva(),
      })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (salvata) => {
          this.seSalveaza.set(false);
          this.editare.set(false);
          this.actualizata.emit(salvata);
        },
        error: (eroare: unknown) => {
          this.seSalveaza.set(false);
          this.aratEroareaSalvarii(eroare);
        },
      });
  }

  protected deschideArhivarea(dialog: HTMLDialogElement): void {
    this.mesajArhivare.set('');
    dialog.showModal();
  }

  protected arhiveaza(dialog: HTMLDialogElement): void {
    this.seArhiveaza.set(true);
    this.mesajArhivare.set('');
    this.firmeService
      .arhiveaza(this.firma().id)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: () => {
          this.seArhiveaza.set(false);
          dialog.close();
          this.arhivata.emit();
        },
        error: (eroare: unknown) => {
          this.seArhiveaza.set(false);
          this.mesajArhivare.set(citesteEroareApi(eroare).mesaj);
        },
      });
  }

  /** Esc closes the confirmation, except while the archive request runs. */
  protected laAnulareArhivare(event: Event): void {
    if (this.seArhiveaza()) {
      event.preventDefault();
    }
  }

  private aratEroareaSalvarii(eroare: unknown): void {
    const { mesaj, erori } = citesteEroareApi(eroare);
    // A duplicate CUI belongs on the CUI field, like in the add dialog.
    if (eroare instanceof HttpErrorResponse && eroare.status === 409) {
      this.eroriCampuri.set({ cui: mesaj });
      return;
    }
    this.eroriCampuri.set(erori);
    const arePeCampuri = CAMPURI_AFISATE.some((camp) => erori[camp]);
    this.mesajSalvare.set(arePeCampuri ? '' : mesaj);
  }
}
