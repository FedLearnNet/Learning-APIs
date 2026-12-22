package de.unihamburg.daibetes.api.analysis.report;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReportMeta {
    private String title;
    private String subtitle;
    private String generatedAt;
}
