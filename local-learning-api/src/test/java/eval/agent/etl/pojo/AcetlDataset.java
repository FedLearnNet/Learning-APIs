package eval.agent.etl.pojo;

import bio.cosy.feddb.local.api.importer.extract.SheetMergeResultDTO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class AcetlDataset {
    // us130, mimic, gdc or synthea
    private String benchmark;
    private String name;
    private String sourcePath;
    private String truthPath;
    private String delimiter;
    private String idColumn;
    private String schemaId;
    private SheetMergeResultDTO merge;
    // Harmonization only: the clinic file the site was generated from, compared value by value
    private String originalPath;
}
