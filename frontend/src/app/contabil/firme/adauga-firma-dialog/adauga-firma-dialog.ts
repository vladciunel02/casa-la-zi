import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  DestroyRef,
  ElementRef,
  afterNextRender,
  computed,
  inject,
  output,
  signal,
  viewChild,
} from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription } from 'rxjs';
import { citesteEroareApi } from '../../../api/eroare-api';
import { AnafFirma, Firma } from '../../../api/firme.model';
import { FirmeService } from '../../../api/firme.service';
import { normalizeazaCui, problemaCui } from '../../../util/cui';
import { PlatitorTvaSwitch } from '../../platitor-tva-switch/platitor-tva-switch';

type TonNotificare = 'ok' | 'avertisment' | 'eroare';

/** The colored note under the CUI field with the result of the ANAF lookup. */
interface NotificareAnaf {
  ton: TonNotificare;
  text: string;
  /** The CUI is already in the cabinet: saving is blocked until it changes. */
  duplicat?: boolean;
}

type CampText = 'denumire' | 'nrRegCom' | 'adresa';

const CAMPURI_AFISATE = ['cui', 'denumire', 'nrRegCom', 'adresa'];

const MESAJ_PRELUAT_DIN_ANAF =
  'Datele au fost preluate din ANAF. Poți modifica orice câmp înainte de salvare.';
const MESAJ_COMPLETEAZA_MANUAL = 'Nu am găsit firma în ANAF. Completează datele manual.';
const MESAJ_ANAF_OCUPAT = 'Căutarea este ocupată momentan. Încearcă din nou în câteva secunde.';

/** Wait this long after the last keystroke, so a CUI still being typed is not looked up. */
const PAUZA_CAUTARE_MS = 600;

/**
 * The "Adaugă firmă" dialog. The page creates it with @if, so every opening starts empty;
 * it opens itself on first render and emits `inchis` when the native dialog closes.
 */
@Component({
  imports: [PlatitorTvaSwitch],
  selector: 'app-adauga-firma-dialog',
  styles: ``,
  templateUrl: './adauga-firma-dialog.html',
})
export class AdaugaFirmaDialog {
  private readonly firmeService = inject(FirmeService);
  private readonly destroyRef = inject(DestroyRef);
  private readonly dialog = viewChild.required<ElementRef<HTMLDialogElement>>('dialog');

  /** The company the backend created. */
  readonly adaugata = output<Firma>();
  readonly inchis = output<void>();

  protected readonly clasaTon: Record<TonNotificare, string> = {
    ok: 'bg-ok-tint text-ok',
    avertisment: 'bg-warn-tint text-warn',
    eroare: 'bg-error-tint text-error',
  };

  protected readonly cui = signal('');
  protected readonly denumire = signal('');
  protected readonly nrRegCom = signal('');
  protected readonly adresa = signal('');
  protected readonly platitorTva = signal(false);

  protected readonly cuiAtins = signal(false);
  protected readonly seCauta = signal(false);
  protected readonly seSalveaza = signal(false);
  protected readonly notificare = signal<NotificareAnaf | null>(null);
  /** Field messages from the backend's `erori`, keyed like FirmaRequest. */
  protected readonly eroriCampuri = signal<Record<string, string>>({});
  /** The general save error, shown only when no field can carry it. */
  protected readonly mesajSalvare = signal('');

  protected readonly cuiNormalizat = computed(() => normalizeazaCui(this.cui()));
  protected readonly cuiValid = computed(() => problemaCui(this.cuiNormalizat()) === null);

  /** As in the design: the format message waits until the field was left or has 2+ characters. */
  private readonly mesajCuiInvalid = computed(() => {
    const cui = this.cuiNormalizat();
    // An empty field, or a lone "R" on the way to "RO", is still being typed.
    if (cui === '' || /^r$/i.test(cui)) {
      return null;
    }
    const seVede = this.cuiAtins() || cui.length >= 2 || /\D/.test(cui);
    return seVede ? problemaCui(cui) : null;
  });

  protected readonly eroareCui = computed(
    () => this.mesajCuiInvalid() ?? this.eroriCampuri()['cui'] ?? null,
  );
  protected readonly cuiDuplicat = computed(() => this.notificare()?.duplicat === true);
  protected readonly cuiAreEroare = computed(() => this.eroareCui() !== null || this.cuiDuplicat());
  protected readonly poateSalva = computed(
    () =>
      this.cuiValid() &&
      !this.cuiDuplicat() &&
      this.denumire().trim() !== '' &&
      !this.seCauta() &&
      !this.seSalveaza(),
  );

  private cautare?: Subscription;
  private temporizator?: ReturnType<typeof setTimeout>;
  /** True while the fields hold exactly what ANAF returned; any edit by hand clears it. */
  private precompletatDinAnaf = false;

  constructor() {
    afterNextRender(() => this.dialog().nativeElement.showModal());
    this.destroyRef.onDestroy(() => this.opresteCautarea());
  }

  protected schimbaCui(text: string): void {
    this.cui.set(text);
    this.opresteCautarea();
    this.notificare.set(null);
    this.stergeEroarea('cui');
    if (this.cuiValid()) {
      this.temporizator = setTimeout(() => this.cautaInAnaf(), PAUZA_CAUTARE_MS);
    }
  }

  protected cautaInAnaf(): void {
    this.cuiAtins.set(true);
    if (!this.cuiValid()) {
      return;
    }
    this.opresteCautarea();
    this.notificare.set(null);
    this.seCauta.set(true);
    this.cautare = this.firmeService.cautaInAnaf(this.cuiNormalizat()).subscribe({
      next: (firma) => {
        this.seCauta.set(false);
        this.precompleteaza(firma);
      },
      error: (eroare: unknown) => {
        this.seCauta.set(false);
        this.aratEroareaAnaf(eroare);
      },
    });
  }

  protected editeaza(camp: CampText, valoare: string): void {
    this[camp].set(valoare);
    this.precompletatDinAnaf = false;
    this.stergeEroarea(camp);
  }

  protected schimbaTva(activ: boolean): void {
    this.platitorTva.set(activ);
    this.precompletatDinAnaf = false;
  }

  protected salveaza(event: Event): void {
    // Without FormsModule the browser would submit the form and reload the page.
    event.preventDefault();
    this.cuiAtins.set(true);
    if (!this.poateSalva()) {
      return;
    }
    this.seSalveaza.set(true);
    this.eroriCampuri.set({});
    this.mesajSalvare.set('');
    this.firmeService
      .adauga({
        cui: this.cuiNormalizat(),
        denumire: this.denumire(),
        nrRegCom: this.nrRegCom(),
        adresa: this.adresa(),
        platitorTva: this.platitorTva(),
      })
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (firma) => {
          this.adaugata.emit(firma);
          this.seSalveaza.set(false);
          this.inchide();
        },
        error: (eroare: unknown) => {
          this.seSalveaza.set(false);
          this.aratEroareaSalvarii(eroare);
        },
      });
  }

  protected inchide(): void {
    this.dialog().nativeElement.close();
  }

  /** Esc closes the dialog, except while saving: the new company must still reach the list. */
  protected laAnulare(event: Event): void {
    if (this.seSalveaza()) {
      event.preventDefault();
    }
  }

  private precompleteaza(firma: AnafFirma): void {
    this.denumire.set(firma.denumire);
    this.nrRegCom.set(firma.nrRegCom);
    this.adresa.set(firma.adresa);
    this.platitorTva.set(firma.platitorTva);
    this.precompletatDinAnaf = true;
    this.eroriCampuri.set({});
    this.notificare.set({ ton: 'ok', text: MESAJ_PRELUAT_DIN_ANAF });
  }

  private aratEroareaAnaf(eroare: unknown): void {
    const raspuns = eroare instanceof HttpErrorResponse ? eroare : null;
    if (raspuns?.status === 409) {
      this.notificare.set({ ton: 'eroare', text: citesteEroareApi(eroare).mesaj, duplicat: true });
    } else if (raspuns?.status === 400) {
      this.notificare.set({ ton: 'eroare', text: citesteEroareApi(eroare).mesaj });
    } else if (raspuns?.status === 503 && raspuns.headers.has('Retry-After')) {
      // The backend's rate limit: ANAF itself may be fine a second later.
      this.notificare.set({ ton: 'avertisment', text: MESAJ_ANAF_OCUPAT });
    } else {
      // 404, ANAF down, or no answer: the form stays usable and is filled in by hand.
      this.golestePrecompletarea();
      this.notificare.set({ ton: 'avertisment', text: MESAJ_COMPLETEAZA_MANUAL });
    }
  }

  private aratEroareaSalvarii(eroare: unknown): void {
    const { mesaj, erori } = citesteEroareApi(eroare);
    if (eroare instanceof HttpErrorResponse && eroare.status === 409) {
      this.notificare.set({ ton: 'eroare', text: mesaj, duplicat: true });
      return;
    }
    this.eroriCampuri.set(erori);
    const arePeCampuri = CAMPURI_AFISATE.some((camp) => erori[camp]);
    this.mesajSalvare.set(arePeCampuri ? '' : mesaj);
  }

  /**
   * Unsubscribing cancels the HTTP request, so an answer for an older CUI never arrives
   * and never overwrites the fields.
   */
  private opresteCautarea(): void {
    clearTimeout(this.temporizator);
    this.cautare?.unsubscribe();
    this.seCauta.set(false);
  }

  /** Data ANAF gave for a previous CUI must not be saved under a new one. */
  private golestePrecompletarea(): void {
    if (!this.precompletatDinAnaf) {
      return;
    }
    this.precompletatDinAnaf = false;
    this.denumire.set('');
    this.nrRegCom.set('');
    this.adresa.set('');
    this.platitorTva.set(false);
  }

  private stergeEroarea(camp: string): void {
    if (this.eroriCampuri()[camp]) {
      const erori = { ...this.eroriCampuri() };
      delete erori[camp];
      this.eroriCampuri.set(erori);
    }
    this.mesajSalvare.set('');
  }
}
