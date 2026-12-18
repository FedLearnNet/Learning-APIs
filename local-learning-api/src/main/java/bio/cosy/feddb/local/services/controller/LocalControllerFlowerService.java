package bio.cosy.feddb.local.services.controller;

import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient;

/**
 * The controller's Flower API: a listener per Flower run, which passes the run's requests of this clinic's SuperNode
 * on to the relay.
 */
@RegisterRestClient(configKey = "controller-flower-api")
@Path("/flower-runs")
public interface LocalControllerFlowerService {

    /**
     * Opens a Flower run's listener; opening it again returns the same one.
     *
     * @param open the run and the relay's Flower address
     * @return where the SuperNode connects to and the certificate it trusts
     */
    @POST
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    FlowerRunOpenedDTO open(FlowerRunOpenDTO open);

    /**
     * Closes a Flower run's listener; an unknown run is no error.
     *
     * @param runId the run
     * @return 204
     */
    @DELETE
    @Path("/{runId}")
    Response close(@PathParam("runId") String runId);

    /**
     * A Flower run to open.
     *
     * @param runId        the step's Flower run
     * @param relayAddress the relay's Flower address (host:port)
     */
    record FlowerRunOpenDTO(String runId, String relayAddress) {
    }

    /**
     * An open Flower run.
     *
     * @param host        the controller's name on the tool's network
     * @param port        the run's port there
     * @param certificate the run's certificate (PEM), which the SuperNode trusts
     */
    record FlowerRunOpenedDTO(String host, Integer port, String certificate) {
    }
}
