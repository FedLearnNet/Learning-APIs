package bio.cosy.feddb.core.api.datamodler.validation;

/**
 * A value that was rejected during normalization or validation, tagged with the reason.
 * Extends {@link IllegalArgumentException} so existing callers that catch it keep working.
 */
public class ValueValidationException extends IllegalArgumentException {
    private final ValidationErrorKind kind;

    public ValueValidationException(ValidationErrorKind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public ValidationErrorKind getKind() {
        return kind;
    }
}
