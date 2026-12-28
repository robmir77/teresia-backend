package it.teresia.api;

import it.teresia.offers.OfferSourceAdapter;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Path("/api/v1/offers")
@Produces(MediaType.APPLICATION_JSON)
public class OffersMapResource {
    @Inject
    OfferMapSearchService searchService;

    @GET
    @Path("/map")
    public Response searchMap(
            @QueryParam("query") String query,
            @QueryParam("lat") Double latitude,
            @QueryParam("lon") Double longitude,
            @QueryParam("radiusKm") Double radiusKm,
            @QueryParam("sort") String sort,
            @QueryParam("retailer") List<String> retailerKeys,
            @QueryParam("limit") Integer limit) {

        String normalizedSort = sort == null || sort.isBlank() ? "price" : sort;
        if (query == null || query.trim().length() < 2 || query.length() > 160
                || latitude == null || longitude == null
                || !Double.isFinite(latitude) || !Double.isFinite(longitude)
                || latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180
                || (radiusKm != null && (!Double.isFinite(radiusKm) || radiusKm < 0.5 || radiusKm > 50))
                || !List.of("price", "unitPrice", "distance").contains(normalizedSort)
                || (retailerKeys != null && retailerKeys.size() > 20)
                || (limit != null && (limit < 1 || limit > 100))) {
            return error(Response.Status.BAD_REQUEST, "INVALID_SEARCH_PARAMETERS",
                    "Specificare prodotto e coordinate valide; raggio e limite devono rispettare i valori consentiti.");
        }

        double radius = radiusKm == null ? 5.0 : radiusKm;
        int resultLimit = limit == null ? 50 : limit;
        OfferMapSearchService.SearchResult result = searchService.search(
                new OfferSourceAdapter.SearchRequest(query.trim(), latitude, longitude,
                        radius, retailerKeys, resultLimit), normalizedSort);

        if (result.unavailable()) {
            String message = result.sources().isEmpty()
                    ? "La ricerca live non è ancora attiva: le fonti commerciali autorizzate non sono state configurate."
                    : "Nessuna fonte commerciale autorizzata è attualmente disponibile.";
            return Response.status(Response.Status.SERVICE_UNAVAILABLE)
                    .entity(new OfferSearchUnavailable("NO_AUTHORIZED_LIVE_SOURCES", message,
                            UUID.randomUUID().toString(), Instant.now(), result.sources()))
                    .build();
        }
        return Response.ok(result.response()).build();
    }

    private Response error(Response.Status status, String code, String message) {
        return Response.status(status)
                .entity(new ApiError(code, message, UUID.randomUUID().toString(), Instant.now()))
                .build();
    }
}
