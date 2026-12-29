package bio.cosy.feddb.local.api.importer.extract.pojo;

import bio.cosy.feddb.core.api.file.FileParsingSettingsDTO;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.File;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResolvedFileInput {
    private File file;
    private FileParsingSettingsDTO parsingSettings;
}
