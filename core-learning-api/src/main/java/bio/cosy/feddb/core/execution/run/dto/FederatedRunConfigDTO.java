package bio.cosy.feddb.core.execution.run.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.ToString;

import java.util.List;

/**
 * Relay/controller configuration for a federated run, sent inside {@link StartRunDTO} and consumed by
 * the app (pyfedappwrap) {@code FederatedRunConfigDTO} (which allows extra fields). Carries the channel
 * and the relay credentials the app/controller needs to join the round. The app's controller URL
 * is configured separately through its FL_RUN__CONTROLLER_COMM_URL environment variable.
 * Unknown fields are ignored: a federation stores its config, and a field removed later (e.g. flowerRelayAddress)
 * must not break reading the configs stored before.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FederatedRunConfigDTO {
    private String channel;

    // Relay credentials (mirrors the proven old-FC ControllerStartLearningRequestDTO field set).
    private String clientId;
    private String clientKey;
    private String relayKey;
    private String coordinatorId;
    private Integer maxNumClients;
    private List<String> orderClientIds;
    private String appVersion;
    // Polling of the controller, as a federated test run in the developer's app engine sets it.
    private Double pollInterval;
    private Double timeout;
    private Integer maxPolls;
    private Boolean useContainerizedController;

    // Flower, a clinic only: the step's Flower run at the relay. The clinic's controller passes the run's requests on to
    // the relay's Flower address of its own configuration.
    private String flowerRunId;

    // Flower, a clinic only: what its SuperNode connects to, the run's listener on the clinic's controller (host:port).
    private String superlinkAddress;

    // Flower: the certificate (PEM) the SuperNode trusts, the controller's for the run; for the platform's
    // aggregator the CA generated for the step.
    private String caCertificate;

    // Flower, the platform's aggregator only: the SuperLink's certificate, signed by the CA, and its private key (PEM).
    private String superlinkCertificate;
    @ToString.Exclude
    private String superlinkPrivateKey;
}
