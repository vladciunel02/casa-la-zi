package ro.casalazi.anaf;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.http.converter.HttpMessageConversionException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import ro.casalazi.errors.anaf.AnafIndisponibilException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Component
public class AnafClient implements RegistruAnaf {
    private static final Logger log = LoggerFactory.getLogger(AnafClient.class);

    private final RestClient client;

    @Autowired
    public AnafClient() {
        this(clientHttp());
    }

    AnafClient(RestClient client) {
        this.client = client;
    }

    private static RestClient clientHttp() {
        var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        var factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().baseUrl("https://webservicesp.anaf.ro")
                .requestFactory(factory).build();
    }

    @Override
    public Optional<AnafFirmaDto> cauta(String cui) {
        // anaf asteapta cui-ul ca numar si data din fusul orar al romaniei.
        long cod = Long.parseLong(cui);
        String data = LocalDate.now(ZoneId.of("Europe/Bucharest")).toString();
        try {
            return client.post().uri("/api/PlatitorTvaRest/v9/tva")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(List.of(Map.of("cui", cod, "data", data)))
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status != 200 && status != 404) {
                            log.warn("Răspuns ANAF cu status HTTP neașteptat: {}.", status);
                            throw new AnafIndisponibilException(null);
                        }
                        // anaf poate confirma un cui negasit printr-un raspuns json cu status 404.
                        var rezultat = interpreteaza(response.bodyTo(RaspunsAnaf.class), cod);
                        if (status == 404 && rezultat.isPresent()) {
                            log.warn("Răspuns ANAF inconsistent: status 404 cu firmă prezentă în found.");
                            throw new AnafIndisponibilException(null);
                        }
                        return rezultat;
                    });
        } catch (RestClientException | HttpMessageConversionException exception) {
            log.warn("Eroare la apelul sau parsarea răspunsului ANAF ({}).", exception.getClass().getSimpleName());
            throw new AnafIndisponibilException(exception);
        }
    }

    private Optional<AnafFirmaDto> interpreteaza(RaspunsAnaf raspuns, long cod) {
        if (raspuns == null) {
            log.warn("Răspuns ANAF gol.");
            throw new AnafIndisponibilException(null);
        }
        List<FirmaAnaf> gasite = raspuns.found();
        List<Long> negasite = raspuns.notFound();
        if (gasite != null && gasite.size() == 1) {
            FirmaAnaf firma = gasite.getFirst();
            if (firma != null && firma.dateGenerale() != null
                    && firma.inregistrareScopTva() != null && firma.stareInactiv() != null) {
                DateGenerale date = firma.dateGenerale();
                Boolean tva = firma.inregistrareScopTva().scpTVA();
                Boolean inactiv = firma.stareInactiv().statusInactivi();
                if (Objects.equals(date.cui(), cod) && date.denumire() != null
                        && tva != null && inactiv != null) {
                    return Optional.of(new AnafFirmaDto(
                            Long.toString(cod),
                            date.denumire(),
                            date.nrRegCom() == null ? "" : date.nrRegCom(),
                            date.adresa() == null ? "" : date.adresa(),
                            tva,
                            inactiv));
                }
            }
        }
        // confirmam absenta firmei doar daca anaf a inclus codul in notfound.
        if (gasite != null && gasite.isEmpty() && negasite != null && negasite.contains(cod)) {
            return Optional.empty();
        }
        log.warn("Răspuns ANAF cu structură neașteptată.");
        throw new AnafIndisponibilException(null);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record RaspunsAnaf(List<FirmaAnaf> found, List<Long> notFound) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record FirmaAnaf(
            @JsonProperty("date_generale") DateGenerale dateGenerale,
            @JsonProperty("inregistrare_scop_Tva") InregistrareScopTva inregistrareScopTva,
            @JsonProperty("stare_inactiv") StareInactiv stareInactiv) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record DateGenerale(Long cui, String denumire, String nrRegCom, String adresa) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record InregistrareScopTva(Boolean scpTVA) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private record StareInactiv(Boolean statusInactivi) {
    }
}
