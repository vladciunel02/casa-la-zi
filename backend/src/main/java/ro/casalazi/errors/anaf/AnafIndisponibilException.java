package ro.casalazi.errors.anaf;

public class AnafIndisponibilException extends RuntimeException {
    public static final String MESAJ =
            "Registrul ANAF nu răspunde. Încearcă din nou sau completează datele de mână.";

    public AnafIndisponibilException(Throwable cauza) {
        super(MESAJ, cauza);
    }
}
