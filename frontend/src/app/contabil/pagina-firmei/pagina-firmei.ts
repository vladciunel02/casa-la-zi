import { HttpErrorResponse } from '@angular/common/http';
import { Component, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { NgIcon, provideIcons } from '@ng-icons/core';
import { phosphorCaretLeft } from '@ng-icons/phosphor-icons/regular';
import { Subscription } from 'rxjs';
import { citesteEroareApi } from '../../api/eroare-api';
import { Firma } from '../../api/firme.model';
import { FirmeService } from '../../api/firme.service';
import { afiseazaCui } from '../../util/cui';
import { DateFirma } from './date-firma/date-firma';

type StarePagina = 'se-incarca' | 'gata' | 'negasita' | 'eroare';

@Component({
  imports: [DateFirma, NgIcon, RouterLink],
  viewProviders: [provideIcons({ phosphorCaretLeft })],
  selector: 'app-pagina-firmei',
  styles: ``,
  templateUrl: './pagina-firmei.html',
})
export class PaginaFirmei {
  private readonly firmeService = inject(FirmeService);
  private readonly router = inject(Router);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly afiseazaCui = afiseazaCui;

  protected readonly firma = signal<Firma | null>(null);
  protected readonly stare = signal<StarePagina>('se-incarca');
  protected readonly mesajEroare = signal('');

  private idFirma = '';
  private cerere?: Subscription;

  constructor() {
    // The same component stays on screen if only :idFirma changes, so follow the parameter.
    inject(ActivatedRoute)
      .paramMap.pipe(takeUntilDestroyed())
      .subscribe((parametri) => {
        this.idFirma = parametri.get('idFirma') ?? '';
        this.incarca();
      });
  }

  protected incarca(): void {
    this.cerere?.unsubscribe();
    this.stare.set('se-incarca');
    this.cerere = this.firmeService
      .detalii(this.idFirma)
      .pipe(takeUntilDestroyed(this.destroyRef))
      .subscribe({
        next: (firma) => {
          this.firma.set(firma);
          this.stare.set('gata');
        },
        error: (eroare: unknown) => {
          // 400 means the id in the address is not even a UUID: for the user, the same missing company.
          if (
            eroare instanceof HttpErrorResponse &&
            (eroare.status === 404 || eroare.status === 400)
          ) {
            this.stare.set('negasita');
            return;
          }
          this.mesajEroare.set(citesteEroareApi(eroare).mesaj);
          this.stare.set('eroare');
        },
      });
  }

  protected laArhivare(): void {
    this.router.navigate(['/contabil/firme']);
  }
}
