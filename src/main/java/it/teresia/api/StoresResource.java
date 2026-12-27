package it.teresia.api;

import it.teresia.stores.StoreCatalogRepository;
import it.teresia.stores.StoreSummary;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Path("/api/v1/stores")
@Produces(MediaType.APPLICATION_JSON)
public class StoresResource {
    @Inject
    StoreCatalogRepository repository;

    @GET
    @Path("/nearby")
    public Response nearby(@QueryParam("lat") Double latitude,
                           @QueryParam("lon") Double longitude,
                           @QueryParam("radiusKm") Double radiusKm,
                           @QueryParam("retailer") List<String> retailerKeys,
                           @QueryParam("limit") Integer limit) {
        if (latitude == null || longitude == null
                || !Double.isFinite(latitude) || !Double.isFinite(longitude)
                || latitude < -90 || latitude > 90
                || longitude < -180 || longitude > 180) {
            return badRequest("INVALID_COORDINATES", "lat and lon must be valid WGS84 coordinates");
        }
        double radius = radiusKm == null ? 5.0 : radiusKm;
        int resultLimit = limit == null ? 50 : limit;
        if (!Double.isFinite(radius) || radius < 0.5 || radius > 50) {
            return badRequest("INVALID_RADIUS", "radiusKm must be between 0.5 and 50");
        }
        if (resultLimit < 1 || resultLimit > 100) {
            return badRequest("INVALID_LIMIT", "limit must be between 1 and 100");
        }
        if (retailerKeys != null && retailerKeys.size() > 20) {
            return badRequest("TOO_MANY_RETAILERS", "At most 20 retailer filters are allowed");
        }
        List<StoreSummary> items = repository.findNearby(
                latitude, longitude, radius, resultLimit, retailerKeys);
        return Response.ok(new NearbyStoresResponse(items)).build();
    }

    @GET
    @Path("/{storeId}")
    public Response detail(@PathParam("storeId") String storeId) {
        final UUID id;
        try {
            id = UUID.fromString(storeId);
        } catch (IllegalArgumentException ex) {
            return badRequest("INVALID_STORE_ID", "storeId must be a UUID");
        }
        return repository.findById(id)
                .map(store -> Response.ok(store).build())
                .orElseGet(() -> Response.status(Response.Status.NOT_FOUND)
                        .entity(new ApiError("STORE_NOT_FOUND", "Store not found",
                                UUID.randomUUID().toString(), Instant.now()))
                        .build());
    }

    private Response badRequest(String code, String message) {
        return Response.status(Response.Status.BAD_REQUEST)
                .entity(new ApiError(code, message, UUID.randomUUID().toString(), Instant.now()))
                .build();
    }

    public record NearbyStoresResponse(List<StoreSummary> items) {}
}
