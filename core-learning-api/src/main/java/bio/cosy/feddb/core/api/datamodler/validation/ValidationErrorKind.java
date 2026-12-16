package bio.cosy.feddb.core.api.datamodler.validation;

/**
 * Why a value was rejected. The rule kinds share their names with {@link DataTypeValidationType}
 * (MIN, MAX, MINLENGTH, MAXLENGTH, PATTERN) so a consumer can look up the violated rule by name.
 */
public enum ValidationErrorKind {
    NOT_ALLOWED_VALUE,
    REQUIRED,
    TYPE,
    DATE,
    MIN,
    MAX,
    MINLENGTH,
    MAXLENGTH,
    PATTERN,
    DUPLICATE_ATOMIC,
    OTHER
}
