package it.teresia.offers;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * Direct connector to Lidl Italia's storefront search endpoint.
 * The endpoint is not a public documented partner API; keep rate-limited and fail-closed
 * behind the source-rights registry. It returns national catalogue listings, not store prices.
 */
@ApplicationScoped
public class LidlOfferSourceAdapter implements OfferSourceAdapter {
    static final String SOURCE_ID = "lidl";
    static final String ENDPOINT = "https://www.lidl.it/q/api/search";
    static final String ACCEPT = "application/mindshift.search+json";
    static final int PAGE_SIZE = 48;

    @ConfigProperty(name = "teresia.sources.lidl.search-url", defaultValue = ENDPOINT)
    String endpoint;

    private final HttpClient httpClient;
    private final LidlSearchParser parser;
    private final Clock clock;
    private static final Object RATE_LIMIT_LOCK = new Object();
    private static long nextAllowedRequestNanos;

    @Inject
    public LidlOfferSourceAdapter(ObjectMapper mapper) {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build(),
                new LidlSearchParser(mapper), Clock.systemUTC());
    }

    LidlOfferSourceAdapter(HttpClient httpClient, LidlSearchParser parser, Clock clock) {
        this.httpClient = httpClient;
        this.parser = parser;
        this.clock = clock;
    }

    @Override public String sourceId() { return SOURCE_ID; }
    @Override public String authorizationRetailerKey() { return "lidl"; }

    @Override public boolean isConfigured() {
        if (endpoint == null || endpoint.isBlank() || "disabled".equalsIgnoreCase(endpoint.trim())) return false;
        try {
            URI uri = URI.create(endpoint);
            return "https".equalsIgnoreCase(uri.getScheme())
                    && "www.lidl.it".equalsIgnoreCase(uri.getHost())
                    && "/q/api/search".equals(uri.getPath())
                    && uri.getUserInfo() == null;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    /** The database rights registry remains the authoritative per-request gate. */
    @Override public boolean isAuthorizedForDownstreamUse() { return true; }

    @Override
    public SearchResult search(SearchRequest request) {
        if (!isConfigured()) throw new IllegalStateException("Lidl search endpoint is not configured");
        if (request == null || request.query() == null || request.query().isBlank()) {
            throw new IllegalArgumentException("Lidl search query is required");
        }
        int fetchSize = Math.min(PAGE_SIZE, Math.max(1, request.limit()));
        String url = endpoint + "?q=" + encode(request.query())
                + "&fetchsize=" + fetchSize
                + "&offset=0&locale=it_IT&assortment=IT&version=2.1.0";
        try {
            awaitRateLimit();
            HttpRequest httpRequest = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(12))
                    .header("Accept", ACCEPT)
                    .header("User-Agent", "Teresia/1.0 (authorized retailer integration)")
                    .GET().build();
            HttpResponse<String> response = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new IllegalStateException("Lidl HTTP status " + response.statusCode());
            }
            var catalog = parser.parse(response.body(), url, request.limit());
            List<Offer> offers = catalog.listings().stream().map(item -> new Offer(
                    item.productId(), "lidl", null, item.title(), null, item.ean(),
                    item.price(), "EUR", null, null, null, null,
                    null, null, false, null,
                    item.productUrl() == null ? url : item.productUrl())).toList();
            return new SearchResult(SOURCE_ID, "Lidl Italia", clock.instant(), catalog.complete(), offers);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Lidl request interrupted", interrupted);
        } catch (IOException exception) {
            throw new IllegalStateException("Lidl request failed", exception);
        }
    }

    private static void awaitRateLimit() throws InterruptedException {
        synchronized (RATE_LIMIT_LOCK) {
            long now;
            while ((now = System.nanoTime()) < nextAllowedRequestNanos) {
                long waitNanos = nextAllowedRequestNanos - now;
                long millis = waitNanos / 1_000_000L;
                int nanos = (int) (waitNanos % 1_000_000L);
                RATE_LIMIT_LOCK.wait(millis, nanos);
            }
            nextAllowedRequestNanos = System.nanoTime() + Duration.ofSeconds(1).toNanos();
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
