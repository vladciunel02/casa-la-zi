import { afiseazaCui, normalizeazaCui, problemaCui } from './cui';

describe('afiseazaCui', () => {
  it('adds the RO prefix for a VAT payer', () => {
    expect(afiseazaCui('14399840', true)).toBe('RO14399840');
  });

  it('shows digits only for a company that does not pay VAT', () => {
    expect(afiseazaCui('14399840', false)).toBe('14399840');
  });
});

describe('normalizeazaCui', () => {
  it('drops the RO prefix in any case and every space', () => {
    expect(normalizeazaCui('RO14399840')).toBe('14399840');
    expect(normalizeazaCui('ro 1439 9840')).toBe('14399840');
    expect(normalizeazaCui(' 14399840 ')).toBe('14399840');
  });
});

describe('problemaCui', () => {
  it('accepts a CUI whose check digit matches', () => {
    expect(problemaCui('14399840')).toBeNull();
  });

  it('rejects an empty CUI', () => {
    expect(problemaCui('')).toBe('CUI-ul e obligatoriu.');
  });

  it('rejects letters, a leading zero and more than 10 digits', () => {
    const format = 'CUI-ul trebuie să aibă între 2 și 10 cifre și să nu înceapă cu 0.';
    expect(problemaCui('12a4')).toBe(format);
    expect(problemaCui('014399840')).toBe(format);
    expect(problemaCui('12345678901')).toBe(format);
  });

  it('rejects a wrong check digit', () => {
    expect(problemaCui('14399841')).toBe('CUI-ul nu e valid: cifra de control nu se potrivește.');
  });
});
