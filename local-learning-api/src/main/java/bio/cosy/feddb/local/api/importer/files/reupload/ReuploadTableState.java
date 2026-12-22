package bio.cosy.feddb.local.api.importer.files.reupload;

import org.eclipse.microprofile.openapi.annotations.media.Schema;

@Schema(description = "How a table fared in the comparison")
public enum ReuploadTableState {
    MATCHED,
    CHANGED,
    MISSING,
    ADDED
}
