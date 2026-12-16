package bio.cosy.feddb.local.api.importer.validation;

import bio.cosy.feddb.core.api.datamodler.validation.ValidationErrorKind;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class ConnectorValidationResultDTO {
    private String message;
    private Long schemaId;
    private boolean valid;
    /** Why the value was rejected; null when valid. */
    private ValidationErrorKind kind;

    public ConnectorValidationResultDTO(String message, Long schemaId, boolean valid) {
        this.message = message;
        this.schemaId = schemaId;
        this.valid = valid;
    }

    public ConnectorValidationResultDTO(String message, Long schemaId, ValidationErrorKind kind) {
        this.message = message;
        this.schemaId = schemaId;
        this.valid = false;
        this.kind = kind;
    }

    public ConnectorValidationResultDTO(String message) {
        this.message = message;
        this.valid = false;
    }

    public ConnectorValidationResultDTO(String message, Long schemaId) {
        this.message = message;
        this.valid = false;
        this.schemaId = schemaId;
    }

    public ConnectorValidationResultDTO(Long schemaId) {
        this.message = "Valid";
        this.schemaId = schemaId;
        this.valid = true;
    }
}
