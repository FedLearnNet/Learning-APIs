package bio.cosy.feddb.local.api.importer.run.patientlog;

import bio.cosy.feddb.core.api.datamodler.validation.ValidationErrorKind;
import bio.cosy.feddb.core.base.BaseEntity;
import bio.cosy.feddb.local.api.importer.run.ConnectorRunEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "connector_run_error_logs",
        indexes = {
                @Index(name = "idx_connector_run_error_logs_run_id", columnList = "run_id")
        })
@Getter
@Setter
@NoArgsConstructor
public class ConnectorRunPatientLogEntity extends BaseEntity {

    @Column(name = "patient_id")
    private String patientId;

    @Column(name = "field")
    private String field;

    /** Schema node the rejected value was mapped to. No foreign key: error rows outlive schema changes. */
    @Column(name = "schema_node_id")
    private Long schemaNodeId;

    @Column(name = "source_column", columnDefinition = "text")
    private String sourceColumn;

    @Column(name = "given_value", columnDefinition = "text")
    private String givenValue;

    @Enumerated(EnumType.STRING)
    @Column(name = "error_kind", length = 32)
    private ValidationErrorKind errorKind;

    @Column(name = "message", columnDefinition = "text")
    private String message;

    @Column(name = "level", length = 20)
    private String level = "ERROR";

    @Enumerated(EnumType.STRING)
    @Column(name = "log_type", length = 20)
    private ConnectorRunPatientLogType logType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "run_id")
    private ConnectorRunEntity run;
}
