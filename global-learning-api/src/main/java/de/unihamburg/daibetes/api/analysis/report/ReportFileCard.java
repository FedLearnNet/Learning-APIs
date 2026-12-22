package de.unihamburg.daibetes.api.analysis.report;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReportFileCard {
    private String fileName;
    private String contentType;
    private long sizeBytes;
    private String role;        // input/output
    private String logicalName; // inputName/outputName
    private String downloadUrl;
    private String fileContent;
    private boolean image;
}
