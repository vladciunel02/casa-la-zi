package ro.casalazi.util;

/** motivul pentru care un cui normalizat este respins la validare. */
public enum ProblemaCui {
    LIPSA("CUI-ul e obligatoriu."),
    FORMAT("CUI-ul trebuie să aibă între 2 și 10 cifre și să nu înceapă cu 0."),
    CIFRA_CONTROL("CUI-ul nu e valid: cifra de control nu se potrivește.");

    public final String mesaj;

    ProblemaCui(String mesaj) {
        this.mesaj = mesaj;
    }
}
