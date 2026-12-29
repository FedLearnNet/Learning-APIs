package bio.cosy.feddb.core.execution.run.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;
import lombok.ToString;

/**
 * The Flower part of a {@link FederatedRunConfigDTO}. Unwrapped there, so its fields stay top-level in the JSON the app
 * gets and a federation stores.
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class FlowerRunConfigDTO {

    // A clinic only: the step's Flower run at the relay. The clinic's controller passes the run's requests on to the
    // relay's Flower address of its own configuration.
    @JsonProperty("flowerRunId")
    private String runId;

    // A clinic only: what its SuperNode connects to, the run's listener on the clinic's controller (host:port).
    private String superlinkAddress;

    // The certificate (PEM) the SuperNode trusts, the controller's for the run; for the platform's aggregator the CA
    // generated for the step.
    private String caCertificate;

    // The platform's aggregator only: the SuperLink's certificate, signed by the CA, and its private key (PEM).
    private String superlinkCertificate;
    @ToString.Exclude
    private String superlinkPrivateKey;
}
