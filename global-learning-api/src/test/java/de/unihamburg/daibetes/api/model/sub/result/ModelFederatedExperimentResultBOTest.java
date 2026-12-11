package de.unihamburg.daibetes.api.model.sub.result;

import bio.cosy.feddb.core.api.model.ModelDTO;
import bio.cosy.feddb.core.api.model.ModelSubDTO;
import bio.cosy.feddb.core.api.model.ModelVersionDTO;
import de.unihamburg.daibetes.api.app.FederatedAppAO;
import de.unihamburg.daibetes.api.app.FederatedAppEntity;
import de.unihamburg.daibetes.api.model.ModelBO;
import de.unihamburg.daibetes.api.model.access.ModelAccessBO;
import de.unihamburg.daibetes.api.model.sub.ModelSubBO;
import de.unihamburg.daibetes.api.model.version.ModelVersionBO;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The model of a training belongs to who started the training, not to the developer of the tool, and a model is
 * never shared between trainings. The clinics that took part get access to it.
 */
class ModelFederatedExperimentResultBOTest {

    private static final Long APP_ID = 1L;
    private static final Long APP_VERSION_ID = 10L;
    private static final Long FIRST_EXPERIMENT_ID = 100L;
    private static final Long SECOND_EXPERIMENT_ID = 200L;
    private static final Long FIRST_MODEL_ID = 1000L;
    private static final Long SECOND_MODEL_ID = 2000L;
    private static final String MODEL_NAME = "Model for App Tool";
    private static final String TRAINER = "trainer";
    private static final String OTHER_TRAINER = "other-trainer";

    private ModelFederatedExperimentResultBO resultBO() {
        ModelFederatedExperimentResultBO bo = new ModelFederatedExperimentResultBO();
        bo.federatedAppAO = mock(FederatedAppAO.class);
        bo.modelBO = mock(ModelBO.class);
        bo.accessBO = mock(ModelAccessBO.class);
        bo.modelVersionBO = mock(ModelVersionBO.class);
        bo.modelSubBO = mock(ModelSubBO.class);

        FederatedAppEntity app = new FederatedAppEntity();
        app.setName("Tool");
        when(bo.federatedAppAO.findById(APP_ID)).thenReturn(app);
        // each call creates the next model
        when(bo.modelBO.createInitial(APP_VERSION_ID, MODEL_NAME)).thenReturn(model(FIRST_MODEL_ID), model(SECOND_MODEL_ID));
        ModelVersionDTO version = new ModelVersionDTO();
        version.setId(5L);
        when(bo.modelVersionBO.createInitialFederated(anyLong(), anyLong())).thenReturn(version);
        when(bo.modelSubBO.createFedInitial(anyLong(), anyLong())).thenReturn(new ModelSubDTO());
        return bo;
    }

    private static ModelDTO model(Long id) {
        ModelDTO model = new ModelDTO();
        model.setId(id);
        return model;
    }

    @Test
    void newModelBelongsToTheTrainerNotTheToolDeveloper() {
        ModelFederatedExperimentResultBO bo = resultBO();

        bo.createModel(APP_ID, APP_VERSION_ID, FIRST_EXPERIMENT_ID, TRAINER, List.of());

        verify(bo.accessBO).createOwner(TRAINER, FIRST_MODEL_ID);
        verify(bo.accessBO, never()).create(anyLong(), anyLong());
        verify(bo.modelVersionBO).createInitialFederated(FIRST_MODEL_ID, FIRST_EXPERIMENT_ID);
    }

    @Test
    void withoutTrainerTheToolDevelopersOwnTheModel() {
        ModelFederatedExperimentResultBO bo = resultBO();

        bo.createModel(APP_ID, APP_VERSION_ID, FIRST_EXPERIMENT_ID, " ", List.of());

        verify(bo.accessBO).create(APP_ID, FIRST_MODEL_ID);
        verify(bo.accessBO, never()).createOwner(anyString(), anyLong());
    }

    @Test
    void trainingsOfTheSameToolVersionGetModelsOfTheirOwn() {
        ModelFederatedExperimentResultBO bo = resultBO();

        bo.createModel(APP_ID, APP_VERSION_ID, FIRST_EXPERIMENT_ID, TRAINER, List.of());
        bo.createModel(APP_ID, APP_VERSION_ID, SECOND_EXPERIMENT_ID, OTHER_TRAINER, List.of());

        verify(bo.modelBO, times(2)).createInitial(APP_VERSION_ID, MODEL_NAME);
        verify(bo.accessBO).createOwner(TRAINER, FIRST_MODEL_ID);
        verify(bo.accessBO).createOwner(OTHER_TRAINER, SECOND_MODEL_ID);
        // neither trainer gets the other's model, and neither result lands in the other's model
        verify(bo.accessBO, never()).createOwner(TRAINER, SECOND_MODEL_ID);
        verify(bo.accessBO, never()).createOwner(OTHER_TRAINER, FIRST_MODEL_ID);
        verify(bo.modelVersionBO).createInitialFederated(FIRST_MODEL_ID, FIRST_EXPERIMENT_ID);
        verify(bo.modelVersionBO).createInitialFederated(SECOND_MODEL_ID, SECOND_EXPERIMENT_ID);
        verify(bo.modelVersionBO, never()).createInitialFederated(eq(FIRST_MODEL_ID), eq(SECOND_EXPERIMENT_ID));
    }

    @Test
    void clinicsThatTookPartGetAccessToTheNewModel() {
        ModelFederatedExperimentResultBO bo = resultBO();
        List<String> clinics = List.of("clinic-account-a", "clinic-account-b");

        bo.createModel(APP_ID, APP_VERSION_ID, FIRST_EXPERIMENT_ID, TRAINER, clinics);

        verify(bo.accessBO).createOwner(TRAINER, FIRST_MODEL_ID);
        verify(bo.accessBO).createParticipants(clinics, FIRST_MODEL_ID);
    }
}
