package de.unihamburg.daibetes.api.analysis.report;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReportView {
    private ReportMeta meta;
    private ReportOverview overview;
    private ReportPerformance performance;
    private List<ReportRunView> runs;
    private List<ReportFileCard> allFiles;
}
