import { afiseazaCui } from './cui';

describe('afiseazaCui', () => {
  it('adds the RO prefix for a VAT payer', () => {
    expect(afiseazaCui('14399840', true)).toBe('RO14399840');
  });

  it('shows digits only for a company that does not pay VAT', () => {
    expect(afiseazaCui('14399840', false)).toBe('14399840');
  });
});
