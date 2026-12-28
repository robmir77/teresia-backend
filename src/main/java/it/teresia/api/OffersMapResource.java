package it.teresia.api;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.UUID;
import java.util.List;

@Path("/api/v1/offers")
@Produces(MediaType.APPLICATION_JSON)
public class OffersMapResource {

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

        // Deliberately fail closed: no commercial source is queried until G1 is passed.
        return error(Response.Status.SERVICE_UNAVAILABLE, "NO_AUTHORIZED_LIVE_SOURCES",
                "La ricerca live non è ancora attiva: le fonti commerciali autorizzate non sono state configurate.");
    }

    private Response error(Response.Status status, String code, String message) {
        String requestId = UUID.randomUUID().toString();
        return Response.status(status)
                .entity(new ApiError(code, message, requestId, Instant.now()))
                .build();
    }
}
