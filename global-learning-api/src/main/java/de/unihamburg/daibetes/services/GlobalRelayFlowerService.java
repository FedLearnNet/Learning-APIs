package de.unihamburg.daibetes.services;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/** The relay's Flower API: which SuperLink the requests of a Flower run go to. */
@RegisterRestClient(configKey = "relay-flower-api")
@Path("/flower-runs")
public interface GlobalRelayFlowerService {

    /**
     * Routes a Flower run to its SuperLink; routing it again replaces the route.
     *
     * @param route the run, its SuperLink and the CA its certificate is checked against
     * @return 204 when routed
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    Response route(FlowerRouteDTO route);

    /**
     * Removes a Flower run's route; an unknown run is no error.
     *
     * @param runId the run
     * @return 204
     */
    @DELETE
    @Path("/{runId}")
    Response remove(@PathParam("runId") String runId);

    /**
     * A Flower run's route.
     *
     * @param runId            the run, the step's public id
     * @param superlinkAddress host:port of the run's SuperLink on the aggregator's network
     * @param caCertificate    the run's CA (PEM)
     * @param serverName       the name the SuperLink's certificate is checked for
     */
    record FlowerRouteDTO(String runId, String superlinkAddress, String caCertificate, String serverName) {
    }
}
