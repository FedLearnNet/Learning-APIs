package de.unihamburg.daibetes.api.analysis.report;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
//To set later in aftermapping has to be a class
public class ReportRunView {
    String type;                 // PREDICTION / WORKFLOW_PREDICTION
    String status;               // SUCCESS/FAILED/...
    String toolDescription;            // "App vX" or "Workflow"
    String toolName;            // "App vX" or "Workflow"

    String appVersionId;
    String workflowId;
    String modelId;
    String name;

    String hyperParamsJson;
    String inputsJson;
    String resultJson;

    List<ReportFileCard> inputs;
    List<ReportFileCard> outputs;

    List<ReportConfiguration> hyperParamsConfig;
    List<ReportConfiguration> inputConfig;
    List<ReportConfiguration> resultConfig;

    boolean hyperParamsEven;
    boolean inputConfigEven;
    boolean resultConfigEven;

    String lastLog;
    String lastError;

    // Tool lifecycle timing. Raw ms values plus pre-formatted labels for the template.
    // hasOverhead is true only when the overhead breakdown is available and the flag is on.
    Long runtimeMs;
    boolean hasOverhead;
    String runtimeLabel;
    String startupLabel;
    String teardownLabel;
    String totalOverheadLabel;
    String wallTotalLabel;
    String overheadPercentLabel;
}
