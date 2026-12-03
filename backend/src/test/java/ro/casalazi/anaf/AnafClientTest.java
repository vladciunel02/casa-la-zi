package ro.casalazi.anaf;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import ro.casalazi.errors.anaf.AnafIndisponibilException;

import java.net.SocketTimeoutException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class AnafClientTest {

    private static final String URL = "https://anaf.example/api/PlatitorTvaRest/v9/tva";

    private MockRestServiceServer server;
    private AnafClient client;

    @BeforeEach
    void configureazaClientul() {
        var builder = RestClient.builder().baseUrl("https://anaf.example");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AnafClient(builder.build());
    }

    @Test
    void raspunsul200CuFirmaGasitaSiCampuriExtraEsteParsat() {
        String azi = LocalDate.now(ZoneId.of("Europe/Bucharest")).toString();
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].cui").value(41982735))
                .andExpect(jsonPath("$[0].data").value(azi))
                .andRespond(withSuccess("""
                        {
                          "cod": 200,
                          "message": "SUCCESS",
                          "found": [
                            {
                              "date_generale": {
                                "cui": 41982735,
                                "denumire": "FIRMA TEST SRL",
                                "nrRegCom": "J16/1/2020",
                                "adresa": "Craiova, Str. Test 1",
                                "telefon": "0700000000"
                              },
                              "inregistrare_scop_Tva": {
                                "scpTVA": true,
                                "perioade_TVA": []
                              },
                              "stare_inactiv": {
                                "statusInactivi": false,
                                "dataInactivare": ""
                              },
                              "campNecunoscut": "ignorat"
                            }
                          ],
                          "notFound": []
                        }
                        """, MediaType.APPLICATION_JSON));

        Optional<AnafFirmaDto> rezultat = client.cauta("41982735");

        assertEquals(Optional.of(new AnafFirmaDto(
                "41982735", "FIRMA TEST SRL", "J16/1/2020", "Craiova, Str. Test 1", true, false)),
                rezultat);
        server.verify();
    }

    @Test
    void raspunsul200CuNotFoundConfirmatReturneazaGol() {
        server.expect(requestTo(URL)).andRespond(withSuccess("""
                {"found":[],"notFound":[999999991]}
                """, MediaType.APPLICATION_JSON));

        assertTrue(client.cauta("999999991").isEmpty());
        server.verify();
    }

    @Test
    void un404CuCuiulConfirmatPoateFiPastratCaRezultatGol() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"found":[],"notFound":[999999991]}
                        """));

        assertTrue(client.cauta("999999991").isEmpty());
        server.verify();
    }

    @Test
    void un404CuFirmaInFoundNuEsteAcceptat() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {
                          "found": [
                            {
                              "date_generale": {"cui": 41982735, "denumire": "FIRMA TEST SRL"},
                              "inregistrare_scop_Tva": {"scpTVA": true},
                              "stare_inactiv": {"statusInactivi": false}
                            }
                          ],
                          "notFound": []
                        }
                        """));

        assertThrows(AnafIndisponibilException.class, () -> client.cauta("41982735"));
        server.verify();
    }

    @Test
    void statusul500DevineAnafIndisponibil() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThrows(AnafIndisponibilException.class, () -> client.cauta("41982735"));
        server.verify();
    }

    @Test
    void jsonulTrunchiatDevineAnafIndisponibil() {
        server.expect(requestTo(URL)).andRespond(withSuccess("{trunchiat", MediaType.APPLICATION_JSON));

        assertThrows(AnafIndisponibilException.class, () -> client.cauta("41982735"));
        server.verify();
    }

    @Test
    void raspunsulHtmlNuDevineRezultatGol() {
        server.expect(requestTo(URL)).andRespond(withSuccess(
                "<html><title>Request Rejected</title></html>", MediaType.TEXT_HTML));

        assertThrows(AnafIndisponibilException.class, () -> client.cauta("9999999994"));
        server.verify();
    }

    @Test
    void timeoutulNuDevineRezultatGol() {
        server.expect(requestTo(URL)).andRespond(withException(new SocketTimeoutException()));

        assertThrows(AnafIndisponibilException.class, () -> client.cauta("1590082"));
        server.verify();
    }
}
