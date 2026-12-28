package it.teresia.offers;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;

/**
 * Direct connector to ALDI Italia's product suggestion endpoint.
 * It remains disabled until endpoint/service point configuration and DB rights approval.
 * The service-point response is never mapped to a Teresia store without independent evidence.
 */
@ApplicationScoped
public class AldiOfferSourceAdapter implements OfferSourceAdapter {
    static final String SOURCE_ID = "aldi";
    static final String ENDPOINT = "https://asl.api.aldi.it/commerce/v3/product-search-suggestion";

    @ConfigProperty(name = "teresia.sources.aldi.endpoint", defaultValue = "disabled")
    String endpoint;

    @ConfigProperty(name = "teresia.sources.aldi.service-point", defaultValue = "disabled")
    String servicePoint;

    private final HttpClient httpClient;
    private final AldiProductSearchParser parser;
    private final Clock clock;
    private static final Object RATE_LIMIT_LOCK = new Object();
    private static long nextAllowedRequestNanos;

    @Inject
    public AldiOfferSourceAdapter(ObjectMapper mapper) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                        .followRedirects(HttpClient.Redirect.NEVER).build(),
                new AldiProductSearchParser(mapper), Clock.systemUTC());
    }

    AldiOfferSourceAdapter(HttpClient httpClient, AldiProductSearchParser parser, Clock clock) {
        this.httpClient = httpClient;
        this.parser = parser;
        this.clock = clock;
    }

    @Override public String sourceId() { return SOURCE_ID; }
    @Override public String authorizationRetailerKey() { return "aldi"; }

    @Override public boolean isConfigured() {
        if (endpoint == null || endpoint.isBlank() || "disabled".equalsIgnoreCase(endpoint.trim())
                || servicePoint == null || !servicePoint.matches("[A-Za-z0-9_-]{1,32}")) return false;
        try {
            URI uri = URI.create(endpoint);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "asl.api.aldi.it".equalsIgnoreCase(uri.getHost())
                    && "/commerce/v3/product-search-suggestion".equals(uri.getPath())
                    && uri.getUserInfo() == null && uri.getQuery() == null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** PostgreSQL SourceRightsAuthorizer is the authoritative per-request rights gate. */
    @Override public boolean isAuthorizedForDownstreamUse() { return true; }

    @Override
    public SearchResult search(SearchRequest request) {
        if (!isConfigured()) throw new IllegalStateException("ALDI search endpoint/service point is not configured");
        if (request == null || request.query() == null || request.query().isBlank()
                || request.query().length() > 160) {
            throw new IllegalArgumentException("ALDI search query must contain 1 to 160 characters");
        }
        String url = endpoint + "?serviceType=walk-in&q=" + encode(request.query())
                + "&servicePoint=" + encode(servicePoint);
        try {
            awaitRateLimit();
            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(12))
                    .header("Accept", "application/json")
                    .header("User-Agent", "Teresia/1.0 (retailer integration)")
                    .GET().build();
            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("ALDI HTTP status " + response.statusCode());
            }
            String contentType = response.headers().firstValue("Content-Type").orElse("");
            if (!contentType.toLowerCase(java.util.Locale.ROOT).contains("json")) {
                throw new IllegalStateException("ALDI response is not JSON");
            }
            var catalog = parser.parse(response.body(), url, request.limit());
            List<Offer> offers = catalog.listings().stream()
                    .filter(AldiProductSearchParser.Listing::eligibleForPhysicalPriceDisplay)
                    .map(item -> new Offer(
                            item.sku(), "aldi", null, item.name(), item.brand(), null,
                            item.amount(), item.currency(), item.unitAmount(), item.unit(),
                            item.packageQuantity(), item.packageUnit(), null, null,
                            false, item.onSaleDate() == null ? (item.notForSaleKnown() && item.notForSale() ? "Non acquistabile online; disponibilità fisica da verificare" : null) : "Disponibile dal " + item.onSaleDate() + (item.notForSaleKnown() && item.notForSale() ? "; non acquistabile online" : ""),
                            url))
                    .toList();
            return new SearchResult(SOURCE_ID, "ALDI Italia", clock.instant(), false, offers);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("ALDI request interrupted", interrupted);
        } catch (IOException exception) {
            throw new IllegalStateException("ALDI request failed", exception);
        }
    }

    private static void awaitRateLimit() throws InterruptedException {
        synchronized (RATE_LIMIT_LOCK) {
            long now;
            while ((now = System.nanoTime()) < nextAllowedRequestNanos) {
                long waitNanos = nextAllowedRequestNanos - now;
                RATE_LIMIT_LOCK.wait(waitNanos / 1_000_000L, (int) (waitNanos % 1_000_000L));
            }
            nextAllowedRequestNanos = System.nanoTime() + Duration.ofSeconds(1).toNanos();
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
