package it.teresia.offers;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.quarkus.runtime.StartupEvent;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.event.Observes;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Optional;

/**
 * Reads AZ Labs retailer/plan metadata at startup. The endpoint is documented
 * as zero-credit and this probe never requests product prices or logs secrets.
 * It deliberately does not enable the commercial source adapter.
 */
@ApplicationScoped
public class AzLabsStoreCatalogProbe {
    private static final Logger LOG = Logger.getLogger(AzLabsStoreCatalogProbe.class);
    private static final URI STORES_URI =
            URI.create("https://azlabs.ai/api/v1/grocery/stores?country=it");

    @ConfigProperty(name = "AZLABS_API_KEY")
    Optional<String> apiKey;

    void onStart(@Observes StartupEvent ignored) {
        String configuredApiKey = apiKey == null ? "" : apiKey.orElse("");
        if (configuredApiKey.isBlank()) {
            LOG.info("AZLABS_CATALOG_PROBE skipped: AZLABS_API_KEY not configured");
            return;
        }
        try {
            HttpRequest request = HttpRequest.newBuilder(STORES_URI)
                    .timeout(Duration.ofSeconds(8))
                    .header("Authorization", "Bearer " + configuredApiKey)
                    .header("X-AZLabs-Client", "teresia")
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                LOG.warnf("AZLABS_CATALOG_PROBE unavailable: HTTP %d", response.statusCode());
                return;
            }

            JsonNode root = new ObjectMapper().readTree(response.body());
            String plan = root.path("plan").asText("unknown");
            JsonNode retailers = root.path("retailers");
            int count = retailers.isArray() ? retailers.size() : 0;
            LOG.infof("AZLABS_CATALOG_PROBE success: country=IT plan=%s retailerCount=%d",
                    safe(plan), count);
            if (retailers.isArray()) {
                for (JsonNode retailer : retailers) {
                    LOG.infof("AZLABS_RETAILER id=%s name=%s includedInPlan=%s",
                            safe(retailer.path("id").asText("unknown")),
                            safe(retailer.path("name").asText("unknown")),
                            retailer.path("includedInPlan").asBoolean(false));
                }
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            LOG.warn("AZLABS_CATALOG_PROBE interrupted");
        } catch (Exception failure) {
            LOG.warnf("AZLABS_CATALOG_PROBE failed: %s", failure.getClass().getSimpleName());
        }
    }

    private static String safe(String value) {
        if (value == null) return "unknown";
        String sanitized = value.replaceAll("[\\r\\n\\t]", " ").replaceAll("[^\\p{L}\\p{N} _.-]", "");
        return sanitized.substring(0, Math.min(sanitized.length(), 80));
    }
}