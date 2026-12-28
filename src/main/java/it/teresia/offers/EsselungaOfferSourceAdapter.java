package it.teresia.offers;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Esselunga Digital Grid connector.
 *
 * It consumes only the exact endpoint supplied by the project owner. The current endpoint
 * is a category/promotion page with a bounded page size; product text filtering is applied
 * to the returned page only and therefore the result is explicitly marked partial whenever
 * the upstream reports more items than it returned. No store identity is inferred.
 */
@ApplicationScoped
public class EsselungaOfferSourceAdapter implements OfferSourceAdapter {
    static final String SOURCE_ID = "esselunga";
    private static final String ALLOWED_HOST = "www.esselunga.it";
    private static final String ALLOWED_PATH = "/services/istituzionale35/digital-grid.condition:";

    @ConfigProperty(name = "teresia.sources.esselunga.endpoint", defaultValue = "disabled")
    String endpoint;

    private final HttpClient httpClient;
    private final EsselungaDigitalGridParser parser;
    private final Clock clock;

    @Inject
    public EsselungaOfferSourceAdapter(ObjectMapper mapper) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build(),
                new EsselungaDigitalGridParser(mapper, Clock.systemUTC()), Clock.systemUTC());
    }

    EsselungaOfferSourceAdapter(HttpClient httpClient, EsselungaDigitalGridParser parser, Clock clock) {
        this.httpClient = httpClient;
        this.parser = parser;
        this.clock = clock;
    }

    @Override public String sourceId() { return SOURCE_ID; }
    @Override public String authorizationRetailerKey() { return "esselunga"; }

    @Override public boolean isConfigured() {
        if (endpoint == null || endpoint.isBlank() || "disabled".equalsIgnoreCase(endpoint.trim())) return false;
        try {
            URI uri = URI.create(endpoint);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && ALLOWED_HOST.equalsIgnoreCase(uri.getHost())
                    && uri.getPath() != null && uri.getPath().startsWith(ALLOWED_PATH)
                    && uri.getPath().endsWith(".json")
                    && uri.getUserInfo() == null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** The database rights registry remains the authoritative per-request authorization gate. */
    @Override public boolean isAuthorizedForDownstreamUse() { return true; }

    @Override
    public SearchResult search(SearchRequest request) {
        if (!isConfigured()) throw new IllegalStateException("Esselunga endpoint is not configured");
        if (request == null) throw new IllegalArgumentException("Search request is required");
        try {
            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(endpoint))
                    .timeout(Duration.ofSeconds(12))
                    .header("Accept", "application/json")
                    .header("User-Agent", "Teresia/1.0 (authorized retailer integration)")
                    .GET().build();
            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) throw new IllegalStateException("Esselunga HTTP status " + response.statusCode());
            String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (!contentType.toLowerCase(Locale.ROOT).contains("json")) {
                throw new IllegalStateException("Esselunga response is not JSON");
            }
            var catalog = parser.parse(response.body(), endpoint, request.limit());
            String query = request.query().trim().toLowerCase(Locale.ROOT);
            List<Offer> matching = catalog.offers().stream()
                    .filter(offer -> offer.productName().toLowerCase(Locale.ROOT).contains(query))
                    .limit(request.limit()).toList();
            return new SearchResult(SOURCE_ID, "Esselunga Digital Grid", clock.instant(),
                    catalog.complete(), matching);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Esselunga request interrupted", interrupted);
        } catch (IOException exception) {
            throw new IllegalStateException("Esselunga request failed", exception);
        }
    }
}
