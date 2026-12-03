package ro.casalazi.firme;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import ro.casalazi.utilizatori.UtilizatorCurent;
import ro.casalazi.anaf.RegistruAnaf;
import ro.casalazi.anaf.AnafFirmaDto;
import ro.casalazi.errors.anaf.AnafIndisponibilException;
import ro.casalazi.errors.anaf.AnafLimitaException;
import java.util.Optional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.HashSet;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.flyway.locations=classpath:db/migration",
        "spring.jpa.open-in-view=false",
        "casalazi.dev.utilizator-curent-id=a0000000-0000-0000-0000-000000000001"
})
class FirmaListaIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    private static final UUID CABINET_A = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID CABINET_B = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @DynamicPropertySource
    static void configureDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Value("${local.server.port}")
    private int port;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private ObjectMapper mapper;

    @MockitoBean
    private UtilizatorCurent utilizatorCurent;

    @MockitoBean
    private RegistruAnaf registru;

    @BeforeEach
    void seedIsolatedDatabase() {
        jdbc.update("DELETE FROM utilizator");
        jdbc.update("DELETE FROM firma");
        jdbc.update("DELETE FROM cabinet");
        jdbc.update("INSERT INTO cabinet (id, denumire) VALUES (?, ?)", CABINET_A, "Cabinet A");
        jdbc.update("INSERT INTO cabinet (id, denumire) VALUES (?, ?)", CABINET_B, "Cabinet B");
        insertFirma("f0000000-0000-0000-0000-000000000001", CABINET_A, "Zeta SRL", "18452300", true);
        insertFirma("f0000000-0000-0000-0000-000000000002", CABINET_A, "Alpha SRL", "30117720", true);
        insertFirma("f0000000-0000-0000-0000-000000000003", CABINET_A, "Arhivata SRL", "27115304", false);
        // Același CUI este permis în alt cabinet.
        insertFirma("f0000000-0000-0000-0000-000000000101", CABINET_B, "Alta firma SRL", "18452300", true);
    }

    private void insertFirma(String id, UUID cabinetId, String denumire, String cui, boolean activ) {
        jdbc.update("""
                INSERT INTO firma (id, cabinet_id, denumire, cui, nr_reg_com, adresa, platitor_tva, activ)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.fromString(id), cabinetId, denumire, cui, "J16/1/2020", "Adresă de test", true, activ);
    }

    private JsonNode getLista() throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/firme"))
                .timeout(Duration.ofSeconds(10)).GET().build();
        try (var client = HttpClient.newHttpClient()) {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            assertEquals(200, response.statusCode());
            assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
            return mapper.readTree(response.body());
        }
    }

    @Test
    void cabinetAReceivesOnlyItsActiveCompaniesInAlphabeticalOrder() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);

        JsonNode lista = getLista();

        assertTrue(lista.isArray());
        assertEquals(2, lista.size());
        assertEquals("Alpha SRL", lista.get(0).path("denumire").asString());
        assertEquals("Zeta SRL", lista.get(1).path("denumire").asString());
        assertEquals("f0000000-0000-0000-0000-000000000002", lista.get(0).path("id").asString());
        assertEquals("f0000000-0000-0000-0000-000000000001", lista.get(1).path("id").asString());
    }

    @Test
    void cabinetBDoesNotReceiveCompaniesFromCabinetA() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_B);

        JsonNode lista = getLista();

        assertEquals(1, lista.size());
        assertEquals("f0000000-0000-0000-0000-000000000101", lista.get(0).path("id").asString());
    }

    @Test
    void cabinetWithoutCompaniesReceivesEmptyArray() throws Exception {
        UUID cabinetGol = UUID.fromString("33333333-3333-3333-3333-333333333333");
        jdbc.update("INSERT INTO cabinet (id, denumire) VALUES (?, ?)", cabinetGol, "Cabinet gol");
        when(utilizatorCurent.cabinetId()).thenReturn(cabinetGol);

        JsonNode lista = getLista();

        assertTrue(lista.isArray());
        assertTrue(lista.isEmpty());
    }

    @Test
    void responseContainsOnlyTheDocumentedDtoFields() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);

        JsonNode firma = getLista().get(0);

        Set<String> fields = new HashSet<>();
        firma.properties().forEach(property -> fields.add(property.getKey()));
        assertEquals(Set.of("id", "denumire", "cui", "nrRegCom", "adresa", "platitorTva", "creatLa"), fields);
        assertEquals("30117720", firma.path("cui").asString());
        assertEquals("J16/1/2020", firma.path("nrRegCom").asString());
        assertEquals("Adresă de test", firma.path("adresa").asString());
        assertTrue(firma.path("platitorTva").isBoolean());
        assertTrue(firma.path("platitorTva").asBoolean());
        assertDoesNotThrow(() -> Instant.parse(firma.path("creatLa").asString()));
    }

    private HttpResponse<String> getDetalii(String id) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/firme/" + id))
                .timeout(Duration.ofSeconds(10)).GET().build();
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }

    @Test
    void returnsDetailsWithTheSameDtoAsTheList() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        var response = getDetalii("f0000000-0000-0000-0000-000000000002");

        assertEquals(200, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        assertEquals(getLista().get(0), mapper.readTree(response.body()));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "f0000000-0000-0000-0000-000000000101",
            "f0000000-0000-0000-0000-000000000003",
            "f0000000-0000-0000-0000-000000000999"
    })
    void otherCabinetArchivedAndMissingCompaniesAllReturnTheSame404(String id) throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        var response = getDetalii(id);

        assertProblem(response, 404, "Not Found", "Firma nu există.", "/api/firme/" + id);
    }

    @Test
    void invalidUuidReturnsRomanianProblemDetail() throws Exception {
        var response = getDetalii("abc");

        assertProblem(response, 400, "Bad Request", "Id-ul firmei nu e valid.", "/api/firme/abc");
    }

    private void assertProblem(HttpResponse<String> response, int status,
                               String title, String detail, String instance) {
        assertEquals(status, response.statusCode());
        assertTrue(response.headers().firstValue("Content-Type").orElse("")
                .startsWith("application/problem+json"));
        JsonNode problem = mapper.readTree(response.body());
        assertEquals(status, problem.path("status").asInt());
        assertEquals(title, problem.path("title").asString());
        assertEquals(detail, problem.path("detail").asString());
        assertEquals(instance, problem.path("instance").asString());
        // Spring poate omite tipul implicit; absența lui înseamnă about:blank.
        assertEquals("about:blank", problem.path("type").asString("about:blank"));
        assertFalse(problem.has("trace"));
    }

    @Test
    void creeazaEditeazaSiArhiveazaFirma() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        String corp = """
                {"cui":"RO 41982735","denumire":"Firma Noua","nrRegCom":"J16/1/2020",
                 "adresa":"Adresa initiala","platitorTva":false}
                """;

        var creata = trimite("POST", "/api/firme", corp);
        assertEquals(201, creata.statusCode(), creata.body());
        assertTrue(creata.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        JsonNode firmaCreata = mapper.readTree(creata.body());
        String idCreat = firmaCreata.path("id").asString();
        String cale = creata.headers().firstValue("Location").orElseThrow();
        assertEquals("/api/firme/" + idCreat, cale);
        assertEquals("41982735", firmaCreata.path("cui").asString());
        assertEquals("Firma Noua", firmaCreata.path("denumire").asString());
        assertEquals("J16/1/2020", firmaCreata.path("nrRegCom").asString());
        assertEquals("Adresa initiala", firmaCreata.path("adresa").asString());
        assertFalse(firmaCreata.path("platitorTva").asBoolean());
        assertDoesNotThrow(() -> Instant.parse(firmaCreata.path("creatLa").asString()));
        assertTrue(contineFirmaInLista(idCreat));

        var duplicatActiv = trimite("POST", "/api/firme", corp);
        assertProblem(duplicatActiv, 409, "Conflict",
                "Firma cu CUI-ul 41982735 există deja în cabinetul tău.", "/api/firme");

        var editata = trimite("PUT", cale, corp.replace("Adresa initiala", "Adresa noua"));
        assertEquals(200, editata.statusCode(), editata.body());
        JsonNode firmaEditata = mapper.readTree(editata.body());
        assertEquals(idCreat, firmaEditata.path("id").asString());
        assertEquals("41982735", firmaEditata.path("cui").asString());
        assertEquals("Adresa noua", firmaEditata.path("adresa").asString());

        assertEquals(204, trimite("POST", cale + "/arhivare", "").statusCode());
        assertFalse(contineFirmaInLista(idCreat));
        assertProblem(trimite("GET", cale, ""), 404, "Not Found", "Firma nu există.", cale);

        var duplicatArhivat = trimite("POST", "/api/firme", corp);
        assertProblem(duplicatArhivat, 409, "Conflict",
                "Firma cu CUI-ul 41982735 e arhivată în cabinetul tău.", "/api/firme");

        var invalid = trimite("POST", "/api/firme", "{}");
        assertProblem(invalid, 400, "Bad Request", "Datele firmei nu sunt complete.", "/api/firme");
        JsonNode erori = mapper.readTree(invalid.body()).path("erori");
        assertEquals("CUI-ul e obligatoriu.", erori.path("cui").asString());
        assertTrue(erori.has("denumire"));
        assertTrue(erori.has("nrRegCom"));
        assertTrue(erori.has("adresa"));
        assertTrue(erori.has("platitorTva"));
    }

    @Test
    void permiteCreareaUneiFirmeCuCuiExistentInAltCabinet() throws Exception {
        insertFirma("f0000000-0000-0000-0000-000000000102", CABINET_B, "Firma Cabinet B", "41982735", true);
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        String corp = """
                {"cui":"RO41982735","denumire":"Firma Cabinet A","nrRegCom":"J16/2/2024",
                 "adresa":"Str. Exemplu 2","platitorTva":true}
                """;

        var creata = trimite("POST", "/api/firme", corp);

        assertEquals(201, creata.statusCode(), creata.body());
        JsonNode body = mapper.readTree(creata.body());
        assertEquals("/api/firme/" + body.path("id").asString(), creata.headers().firstValue("Location").orElseThrow());
        assertEquals("41982735", body.path("cui").asString());
        assertEquals("Firma Cabinet A", body.path("denumire").asString());
        assertTrue(contineFirmaInLista(body.path("id").asString()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT"})
    void respingePostSiPutCandDoarCuiulAreCifraDeControlGresita(String metoda) throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        String cale = metoda.equals("POST") ? "/api/firme"
                : "/api/firme/f0000000-0000-0000-0000-000000000001";
        String corp = """
                {"cui":"12345678","denumire":"Firma Valida","nrRegCom":"J16/1/2020",
                 "adresa":"Adresa valida","platitorTva":true}
                """;

        var raspuns = trimite(metoda, cale, corp);

        assertProblem(raspuns, 400, "Bad Request",
                "CUI-ul nu e valid: cifra de control nu se potrivește.", cale);
        JsonNode erori = mapper.readTree(raspuns.body()).path("erori");
        assertEquals(1, erori.size());
        assertEquals("CUI-ul nu e valid: cifra de control nu se potrivește.", erori.path("cui").asString());
    }

    @Test
    void respingePostCandDoarCuiulLipseste() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        String corp = """
                {"cui":"","denumire":"Firma Valida","nrRegCom":"J16/1/2020",
                 "adresa":"Adresa valida","platitorTva":true}
                """;

        var raspuns = trimite("POST", "/api/firme", corp);

        assertProblem(raspuns, 400, "Bad Request", "CUI-ul e obligatoriu.", "/api/firme");
        JsonNode erori = mapper.readTree(raspuns.body()).path("erori");
        assertEquals(1, erori.size());
        assertEquals("CUI-ul e obligatoriu.", erori.path("cui").asString());
    }

    @Test
    void respingePostCandDoarCuiulAreFormatInvalid() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        String corp = """
                {"cui":"018452300","denumire":"Firma Valida","nrRegCom":"J16/1/2020",
                 "adresa":"Adresa valida","platitorTva":true}
                """;

        var raspuns = trimite("POST", "/api/firme", corp);

        String mesaj = "CUI-ul trebuie să aibă între 2 și 10 cifre și să nu înceapă cu 0.";
        assertProblem(raspuns, 400, "Bad Request", mesaj, "/api/firme");
        JsonNode erori = mapper.readTree(raspuns.body()).path("erori");
        assertEquals(1, erori.size());
        assertEquals(mesaj, erori.path("cui").asString());
    }

    @Test
    void respingeCautareAnafCuCuiCuFormatInvalid() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);

        var raspuns = trimite("GET", "/api/anaf/abc", "");

        assertProblem(raspuns, 400, "Bad Request",
                "CUI-ul trebuie să aibă între 2 și 10 cifre și să nu înceapă cu 0.", "/api/anaf/abc");
        verifyNoInteractions(registru);
    }

    @Test
    void respingePutCandSchimbaCuiulCatreUnulExistentInCabinet() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        String cale = "/api/firme/f0000000-0000-0000-0000-000000000001";

        var catreActiv = trimite("PUT", cale, """
                {"cui":"30117720","denumire":"Zeta SRL","nrRegCom":"J16/1/2020",
                 "adresa":"Adresă de test","platitorTva":true}
                """);
        assertProblem(catreActiv, 409, "Conflict",
                "Firma cu CUI-ul 30117720 există deja în cabinetul tău.", cale);

        var catreArhivat = trimite("PUT", cale, """
                {"cui":"27115304","denumire":"Zeta SRL","nrRegCom":"J16/1/2020",
                 "adresa":"Adresă de test","platitorTva":true}
                """);
        assertProblem(catreArhivat, 409, "Conflict",
                "Firma cu CUI-ul 27115304 e arhivată în cabinetul tău.", cale);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "f0000000-0000-0000-0000-000000000101",
            "f0000000-0000-0000-0000-000000000003",
            "f0000000-0000-0000-0000-000000000999"
    })
    void putSiArhivarePeFirmaArhivataDinAltCabinetSauInexistentaReturneaza404(String id) throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        String corp = """
                {"cui":"41982735","denumire":"Firma Validata","nrRegCom":"J16/1/2020",
                 "adresa":"Adresa valida","platitorTva":true}
                """;

        assertProblem(trimite("PUT", "/api/firme/" + id, corp),
                404, "Not Found", "Firma nu există.", "/api/firme/" + id);
        assertProblem(trimite("POST", "/api/firme/" + id + "/arhivare", ""),
                404, "Not Found", "Firma nu există.", "/api/firme/" + id + "/arhivare");
    }

    @Test
    void cautaInAnafDupaValidareaCuiuluiSiACabinetului() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        assertProblem(trimite("GET", "/api/anaf/12345678", ""), 400, "Bad Request",
                "CUI-ul nu e valid: cifra de control nu se potrivește.", "/api/anaf/12345678");
        assertProblem(trimite("GET", "/api/anaf/18452300", ""), 409, "Conflict",
                "Firma cu CUI-ul 18452300 există deja în cabinetul tău.", "/api/anaf/18452300");
        assertProblem(trimite("GET", "/api/anaf/27115304", ""), 409, "Conflict",
                "Firma cu CUI-ul 27115304 e arhivată în cabinetul tău.", "/api/anaf/27115304");
        verifyNoInteractions(registru);

        when(registru.cauta("41982735"))
                .thenReturn(Optional.of(new AnafFirmaDto("41982735", "Firma ANAF",
                        "J16/1/2020", "Adresa", true, false)))
                .thenReturn(Optional.empty())
                .thenThrow(new AnafIndisponibilException(null));
        String cale = "/api/anaf/RO41982735";

        var gasita = trimite("GET", cale, "");
        assertEquals(200, gasita.statusCode(), gasita.body());
        assertTrue(gasita.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        JsonNode anafBody = mapper.readTree(gasita.body());
        assertEquals("41982735", anafBody.path("cui").asString());
        assertEquals("Firma ANAF", anafBody.path("denumire").asString());
        assertEquals("J16/1/2020", anafBody.path("nrRegCom").asString());
        assertEquals("Adresa", anafBody.path("adresa").asString());
        assertTrue(anafBody.path("platitorTva").asBoolean());
        assertFalse(anafBody.path("inactiv").asBoolean());

        assertProblem(trimite("GET", cale, ""), 404, "Not Found",
                "ANAF nu are o firmă cu CUI-ul 41982735.", cale);
        assertProblem(trimite("GET", cale, ""), 503, "Service Unavailable",
                "Registrul ANAF nu răspunde. Încearcă din nou sau completează datele de mână.", cale);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT"})
    void respingeCorpulJsonNull(String metoda) throws Exception {
        String cale = metoda.equals("POST") ? "/api/firme"
                : "/api/firme/f0000000-0000-0000-0000-000000000001";
        var raspuns = trimite(metoda, cale, "null");

        assertProblem(raspuns, 400, "Bad Request", "Datele firmei nu sunt complete.", cale);
        assertEquals("Corpul cererii este obligatoriu.",
                mapper.readTree(raspuns.body()).path("erori").path("corp").asString());
    }

    @Test
    void semnaleazaLimitaAnafCuRetryAfter() throws Exception {
        when(utilizatorCurent.cabinetId()).thenReturn(CABINET_A);
        when(registru.cauta("41982735")).thenThrow(new AnafLimitaException());

        var raspuns = trimite("GET", "/api/anaf/41982735", "");

        assertProblem(raspuns, 503, "Service Unavailable",
                "Registrul ANAF nu răspunde. Încearcă din nou sau completează datele de mână.", "/api/anaf/41982735");
        assertEquals("1", raspuns.headers().firstValue("Retry-After").orElseThrow());
    }

    @Test
    void erorileSpringMvcReturneazaProblemDetailInRomana() throws Exception {
        String rutaFirma = "/api/firme/f0000000-0000-0000-0000-000000000001";
        assertProblem(trimite("DELETE", rutaFirma, ""), 405, "Method Not Allowed",
                "Metoda HTTP nu este permisă pentru această rută.", rutaFirma);
        assertProblem(trimiteCuTip("POST", "/api/firme", "text/plain", "salut"), 415, "Unsupported Media Type",
                "Tipul de conținut al cererii nu este acceptat.", "/api/firme");
        assertProblem(trimite("GET", "/api/inexistent", ""), 404, "Not Found",
                "Resursa cerută nu există.", "/api/inexistent");
    }

    private boolean contineFirmaInLista(String id) throws Exception {
        for (JsonNode firma : getLista()) {
            if (id.equals(firma.path("id").asString())) {
                return true;
            }
        }
        return false;
    }

    private HttpResponse<String> trimite(String metoda, String cale, String corp) throws Exception {
        return trimiteCuTip(metoda, cale, "application/json", corp);
    }

    private HttpResponse<String> trimiteCuTip(String metoda, String cale, String contentType, String corp)
            throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + cale))
                .header("Content-Type", contentType).timeout(Duration.ofSeconds(10))
                .method(metoda, HttpRequest.BodyPublishers.ofString(corp)).build();
        try (var client = HttpClient.newHttpClient()) {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        }
    }
}
