package bio.cosy.feddb.local.api.importer.run.patientlog;

import bio.cosy.feddb.core.api.datamodler.validation.ValidationErrorKind;
import bio.cosy.feddb.core.base.BaseDTO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode(callSuper = true)
public class ConnectorRunPatientLogDTO extends BaseDTO {

    private String patientId;
    private String field;
    private Long schemaNodeId;
    private String sourceColumn;
    private String givenValue;
    private ValidationErrorKind errorKind;
    private String message;
    private String level = "ERROR";
    private ConnectorRunPatientLogType logType;
    private Long runId;

    /** A patient error: one rejected value (or one failed patient) of a connector run. */
    public static ConnectorRunPatientLogDTO patientError(Long runId, ConnectorRunPatientLogType logType, String patientId,
                                                         Long schemaNodeId, String sourceColumn, String givenValue,
                                                         ValidationErrorKind kind, String message) {
        ConnectorRunPatientLogDTO dto = new ConnectorRunPatientLogDTO();
        dto.setRunId(runId);
        dto.setLogType(logType);
        dto.setPatientId(patientId);
        dto.setSchemaNodeId(schemaNodeId);
        dto.setSourceColumn(sourceColumn);
        dto.setGivenValue(givenValue);
        dto.setErrorKind(kind);
        dto.setMessage(message);
        dto.setLevel("ERROR");
        return dto;
    }
}
