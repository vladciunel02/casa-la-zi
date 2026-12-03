package ro.casalazi.errors.firme;

import ro.casalazi.util.ProblemaCui;

public class CuiInvalidException extends RuntimeException {
    public CuiInvalidException(ProblemaCui problema) {
        super(problema.mesaj);
    }
}
