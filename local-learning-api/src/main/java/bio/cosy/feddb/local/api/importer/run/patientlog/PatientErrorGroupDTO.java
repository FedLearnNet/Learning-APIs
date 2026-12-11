package bio.cosy.feddb.local.api.importer.run.patientlog;

import bio.cosy.feddb.core.api.datamodler.validation.ValidationErrorKind;
import lombok.Data;

import java.util.List;

/**
 * Patient errors of one run that share a schema node, error kind and given value. Rows of runs from before
 * error kinds existed (no kind) and rows without a schema node group by message instead.
 */
@Data
public class PatientErrorGroupDTO {
    /** Id of the first row of the group; the handle for listing the group's rows. */
    private Long groupId;
    private Long schemaNodeId;
    private ValidationErrorKind errorKind;
    private String givenValue;
    private List<String> sourceColumns;
    private String message;
    private long affectedPatients;
    private long errorCount;
}
