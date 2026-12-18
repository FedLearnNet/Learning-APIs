package de.unihamburg.daibetes.execution.federation;

import bio.cosy.feddb.core.base.BaseEntity;
import bio.cosy.feddb.core.execution.run.dto.FederatedRunConfigDTO;
import de.unihamburg.daibetes.api.project.training.federated.FlowerRunCertificates;
import de.unihamburg.daibetes.execution.step.ExecutionRunStepEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.util.LinkedHashMap;
import java.util.Map;

@Setter
@Getter
@Entity
@Table(name = "execution_federation")
public class ExecutionFederationEntity extends BaseEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "step_id", nullable = false, unique = true, updatable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ExecutionRunStepEntity step;

    @Column(name = "total_rounds")
    private Integer totalRounds;

    @Column(name = "current_round")
    private Integer currentRound = 0;

    @Column(name = "start_aggregator")
    private Boolean startAggregator;

    // Relay channel, keys and controller polling; holds secrets, never sent to a frontend as it is.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "config", columnDefinition = "jsonb")
    private FederatedRunConfigDTO config;

    // Relay client id per participant, so a certificate is only signed for the id a participant owns.
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "relay_client_ids", columnDefinition = "jsonb")
    private Map<String, String> relayClientIds = new LinkedHashMap<>();

    // True once the relay run of the step was stopped on the relay server.
    @Column(name = "relay_stopped")
    private Boolean relayStopped;

    // Flower steps only: the step's own CA and SuperLink leaf (PEM), generated when the step starts (see
    // FlowerRunCertificates). Clinics get the CA certificate, the platform's aggregator all three.
    @Column(name = "flower_ca_certificate", columnDefinition = "TEXT")
    private String flowerCaCertificate;

    @Column(name = "flower_superlink_certificate", columnDefinition = "TEXT")
    private String flowerSuperlinkCertificate;

    // A secret: only ever sent to the step's own aggregator attempt.
    @Column(name = "flower_superlink_private_key", columnDefinition = "TEXT")
    private String flowerSuperlinkPrivateKey;

    /** Stores a Flower step's certificates. */
    public void setFlowerCertificates(FlowerRunCertificates.Material material) {
        flowerCaCertificate = material.caCertificate();
        flowerSuperlinkCertificate = material.superlinkCertificate();
        flowerSuperlinkPrivateKey = material.superlinkPrivateKey();
    }

    /** Drops the SuperLink's private key once the step ended: nothing needs it any more. */
    public void forgetFlowerPrivateKey() {
        flowerSuperlinkPrivateKey = null;
    }
}
