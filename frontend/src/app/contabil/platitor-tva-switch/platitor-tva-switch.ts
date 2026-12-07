import { Component, input, model } from '@angular/core';

/** The "Plătitor de TVA" switch, shared by the add and edit forms of a company. */
@Component({
  imports: [],
  selector: 'app-platitor-tva-switch',
  styles: ``,
  templateUrl: './platitor-tva-switch.html',
})
export class PlatitorTvaSwitch {
  /** On or off, bound two-way by the form that owns it. */
  readonly activ = model(false);
  /** Id of the switch button, which the label points to. Unique on the page. */
  readonly idCamp = input.required<string>();
  readonly textAjutor = input('');
  readonly clasaEticheta = input('font-medium text-graphite');
}
