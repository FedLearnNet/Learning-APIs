package eval.agent.etl.setting;

import bio.cosy.feddb.local.config.FLNetClientConfig;
import eval.agent.etl.pojo.AcetlDataset;
import lombok.AllArgsConstructor;

import java.util.Optional;

/**
 * The cohort of a dataset, subscribed to its schema.
 */
@AllArgsConstructor
public class AcetlSubscription implements FLNetClientConfig.AutoSubscribeGroupConfig {

    private final AcetlDataset dataset;

    @Override
    public String globalSchemaId() {
        return dataset.getSchemaId();
    }

    @Override
    public String cohortName() {
        return dataset.getName();
    }

    @Override
    public Optional<String> etlDataPath() {
        return Optional.of(dataset.getSourcePath());
    }

    @Override
    public Optional<String> connectorPath() {
        return Optional.empty();
    }

    @Override
    public Optional<String> addForUser() {
        return Optional.empty();
    }

    @Override
    public Boolean useDefaultCohortPermission() {
        return true;
    }

    @Override
    public FLNetClientConfig.DefaultCohortPermission defaultCohortPermission() {
        return null;
    }

    @Override
    public Boolean fileWatching() {
        return false;
    }
}
