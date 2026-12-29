package de.unihamburg.daibetes.api.analysis.report;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Aggregate runtime across the runs in this report (the multi-run reproducibility view).
 * mean/sd are pre-formatted for display; overheadEnabled mirrors the config flag so the
 * template can decide whether to show the overhead columns at all.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ReportPerformance {
    private boolean hasRuntime;
    private int runtimeCount;
    private String runtimeMean;
    private String runtimeSd;
    private boolean overheadEnabled;
}
