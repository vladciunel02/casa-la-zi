package ro.casalazi.errors.anaf;

public class AnafLimitaException extends RuntimeException {

    public AnafLimitaException() {
        super(AnafIndisponibilException.MESAJ);
    }
}
