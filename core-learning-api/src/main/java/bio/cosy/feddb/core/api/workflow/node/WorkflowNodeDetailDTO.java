package bio.cosy.feddb.core.api.workflow.node;

import bio.cosy.feddb.core.api.app.FederatedAppDetailDTO;
import bio.cosy.feddb.core.api.app.FederatedAppVersionDTO;
import bio.cosy.feddb.core.api.app.config.ToolInputConfigDTO;
import bio.cosy.feddb.core.api.model.ModelDetailDTO;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

@EqualsAndHashCode(callSuper = true)
@Data
@JsonIgnoreProperties(value = {"appInputConfig"},
        ignoreUnknown = true)
public class WorkflowNodeDetailDTO extends WorkflowNodeDTO {
    private FederatedAppDetailDTO appDetail;
    private ModelDetailDTO modelDetail;

    public List<ToolInputConfigDTO> getAppInputConfig() {
        if (appDetail == null || appDetail.getAppConfig() == null || appDetail.getAppConfig().getInput() == null) {
            return List.of();
        }
        return appDetail.getAppConfig().getInput();
    }


    /**
     * A Flower tool always needs it: a clinic's SuperNode connects to the platform's SuperLink over the internet. It
     * also makes clinics decide on such a training by hand.
     *
     * @return whether the node's tool needs internet access
     */
    public boolean needsInternetAccess() {
        if (usesFlower()) {
            return true;
        }
        return resolveAccessFlag(FederatedAppVersionDTO::getNeedsInternetAccess,
                FederatedAppDetailDTO::getNeedsInternetAccess);
    }


    public boolean needsHostAccess() {
        return resolveAccessFlag(FederatedAppVersionDTO::getNeedsHostAccess,
                FederatedAppDetailDTO::getNeedsHostAccess);
    }


    public boolean needsFederatedLearningAccess() {
        if (Boolean.TRUE.equals(getSupportsFederatedLearning())) {
            return true;
        }
        return appDetail != null && Boolean.TRUE.equals(appDetail.getSupportsFederatedLearning());
    }

    private boolean resolveAccessFlag(Function<FederatedAppVersionDTO, Boolean> fromVersion,
                                      Function<FederatedAppDetailDTO, Boolean> fromApp) {
        return pinnedVersion()
                .map(fromVersion)
                .or(() -> Optional.ofNullable(appDetail).map(fromApp))
                .orElse(Boolean.FALSE);
    }


    private Optional<FederatedAppVersionDTO> pinnedVersion() {
        if (appDetail == null || appDetail.getVersions() == null || getFederatedAppVersionId() == null) {
            return Optional.empty();
        }
        return appDetail.getVersions().stream()
                .filter(Objects::nonNull)
                .filter(version -> getFederatedAppVersionId().equals(version.getId()))
                .findFirst();
    }

}
