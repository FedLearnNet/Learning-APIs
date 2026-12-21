package de.unihamburg.daibetes.api.model.access;

import bio.cosy.feddb.core.api.model.ModelAccess;
import bio.cosy.feddb.core.api.model.ModelAccessDTO;
import bio.cosy.feddb.core.api.model.ModelPublishStatus;
import bio.cosy.feddb.core.base.BaseBo;
import de.unihamburg.daibetes.api.app.author.FederatedAppAuthorBO;
import de.unihamburg.daibetes.api.model.ModelAO;
import de.unihamburg.daibetes.api.model.ModelEntity;
import de.unihamburg.daibetes.api.model.sub.ModelSubAO;
import de.unihamburg.daibetes.api.model.sub.ModelSubEntity;
import de.unihamburg.daibetes.api.model.version.ModelVersionEntity;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;

import java.util.Collection;
import java.util.List;
import java.util.Objects;


@ApplicationScoped
public class ModelAccessBO extends BaseBo<ModelAccessDTO, ModelAccessEntity, ModelAccessAO, ModelAccessMapper> {

    @Inject
    FederatedAppAuthorBO authorBO;

    @Inject
    ModelSubAO subAO;

    @Inject
    ModelAO modelAO;

    public List<ModelAccessDTO> getAllForModel(Long modelId) {
        return mapper.entitiesToDtos(ao.getAllForModel(modelId));
    }

    public List<ModelAccessDTO> getAllOwnedModel(String keycloakId) {
        return mapper.entitiesToDtos(ao.getAllOwnedModel(keycloakId));
    }

    public boolean isUserOwner(String keycloakId, Long modelId) {
        return hasUserRights(keycloakId, modelId, ModelAccess.CREATED);
    }

    public boolean hasUserRights(String keycloakId, Long modelId, ModelAccess access) {
        return ao.byUserRights(keycloakId, modelId, access).isPresent();
    }

    public boolean hasUserAnyRights(String keycloakId, Long modelId) {
        return keycloakId != null && ao.byUserAnyRights(keycloakId, modelId).isPresent();
    }

    public boolean canView(String keycloakId, Long modelId) {
        return hasUserAnyRights(keycloakId, modelId)
                || modelAO.findByIdOptional(modelId).map(ModelAccessBO::isPublished).orElse(false);
    }

    public boolean canViewSub(String keycloakId, ModelSubEntity sub) {
        ModelVersionEntity version = sub.getModelVersion();
        ModelEntity model = version.getModel();
        return hasUserAnyRights(keycloakId, model.getId())
                || (isPublished(model) && version.getPublishStatus() == ModelPublishStatus.PUBLISHED);
    }

    public boolean hasUserAnyRightsBySubId(String keycloakId, Long modelSubId) {
        return hasUserAnyRights(keycloakId, modelIdOfSub(modelSubId));
    }

    public boolean isUserOwnerBySubId(String keycloakId, Long modelSubId) {
        return isUserOwner(keycloakId, modelIdOfSub(modelSubId));
    }

    private Long modelIdOfSub(Long modelSubId) {
        return subAO.findByIdOptional(modelSubId).orElseThrow(NotFoundException::new).getModelVersion().getModel().getId();
    }

    private static boolean isPublished(ModelEntity model) {
        return model.getPublishStatus() == ModelPublishStatus.PUBLISHED;
    }

    public void create(Long appId, Long modelId) {
        authorBO.getAllForApp(appId).forEach(author -> createOwner(author.getKeycloakId(), modelId));
    }

    public void createOwner(String keycloakId, Long modelId) {
        ModelAccessDTO access = new ModelAccessDTO();
        access.setKeycloakId(keycloakId);
        access.setAccess(ModelAccess.CREATED);
        access.setModelId(modelId);
        create(access);
    }

    public void createParticipants(Collection<String> keycloakIds, Long modelId) {
        keycloakIds.stream()
                .filter(Objects::nonNull)
                .filter(keycloakId -> !keycloakId.isBlank())
                .distinct()
                .filter(keycloakId -> !hasUserAnyRights(keycloakId, modelId))
                .forEach(keycloakId -> {
                    ModelAccessDTO access = new ModelAccessDTO();
                    access.setKeycloakId(keycloakId);
                    access.setAccess(ModelAccess.PARTICIPANT);
                    access.setModelId(modelId);
                    create(access);
                });
    }

    public ModelAccessDTO getCreator(Long modelId) {
        return mapper.entityToDto(ao.getCreator(modelId));
    }
}
