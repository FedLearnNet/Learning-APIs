package bio.cosy.feddb.local.api.importer.files.reupload;

import bio.cosy.feddb.local.api.importer.files.table.ColumnNames;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReuploadTableDiffDTO {
    private String name;
    private ReuploadTableState state;
    private List<String> missingColumns;
    private List<String> notFoundColumns;

    public static ReuploadTableDiffDTO of(
            String name,
            List<String> missingColumns,
            List<String> notFoundColumns
    ) {
        ReuploadTableState state = missingColumns.isEmpty() && notFoundColumns.isEmpty()
                ? ReuploadTableState.MATCHED
                : ReuploadTableState.CHANGED;
        return new ReuploadTableDiffDTO(name, state, missingColumns, notFoundColumns);
    }

    public static ReuploadTableDiffDTO missing(String name, List<String> columns) {
        return new ReuploadTableDiffDTO(name, ReuploadTableState.MISSING, ColumnNames.unqualify(columns), List.of());
    }

    public static ReuploadTableDiffDTO added(String name, List<String> columns) {
        return new ReuploadTableDiffDTO(name, ReuploadTableState.ADDED, List.of(), ColumnNames.unqualify(columns));
    }

    public boolean matches() {
        return state == ReuploadTableState.MATCHED;
    }
}
