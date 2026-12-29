package bio.cosy.feddb.local.api.importer.files.table;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Map;

/**
 * Contiguous rows sharing the same raw grouping-column value.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TableDataGroup {
    private String key;
    private List<Map<String, Object>> rows;
}
