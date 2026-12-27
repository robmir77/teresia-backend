package it.teresia.api;

import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

import java.time.Instant;
import java.util.UUID;

@Path("/api/v1/stores")
@Produces(MediaType.APPLICATION_JSON)
public class StoresResource {

    @GET
    @Path("/nearby")
    public Response nearby(
            @QueryParam("lat") Double latitude,
            @QueryParam("lon") Double longitude,
            @QueryParam("radiusKm") Double radiusKm) {

        if (latitude == null || longitude == null || latitude < -90 || latitude > 90
                || longitude < -180 || longitude > 180
                || (radiusKm != null && (radiusKm < 0.5 || radiusKm > 50))) {
            return error(Response.Status.BAD_REQUEST, "INVALID_GEO_PARAMETERS",
                    "Specificare coordinate valide e un raggio compreso tra 0,5 e 50 km.");
        }

        return error(Response.Status.SERVICE_UNAVAILABLE, "STORE_CATALOG_NOT_CONFIGURED",
                "Il catalogo dei punti vendita non è ancora configurato per l'ambiente.");
    }

    private Response error(Response.Status status, String code, String message) {
        String requestId = UUID.randomUUID().toString();
        return Response.status(status)
                .entity(new ApiError(code, message, requestId, Instant.now()))
                .build();
    }
}
