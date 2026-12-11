package de.unihamburg.daibetes.api.model;

import bio.cosy.feddb.core.api.model.ModelDTO;
import bio.cosy.feddb.core.api.model.ModelDetailDTO;
import bio.cosy.feddb.core.api.model.ModelSubDTO;
import bio.cosy.feddb.core.api.model.ModelSubDataDTO;
import bio.cosy.feddb.core.api.model.ModelVersionDTO;
import de.unihamburg.daibetes.api.model.access.ModelAccessBO;
import de.unihamburg.daibetes.api.model.sub.ModelSubBO;
import de.unihamburg.daibetes.api.model.version.ModelVersionBO;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The model of a platform training belongs to who started the training, not to the developer of the tool, and a
 * model is never shared between trainings.
 */
class ModelBOSaveModelTest {

    private static final Long APP_ID = 1L;
    private static final Long APP_VERSION_ID = 10L;
    private static final Long FIRST_EXPERIMENT_ID = 100L;
    private static final Long SECOND_EXPERIMENT_ID = 200L;
    private static final Long FIRST_MODEL_ID = 1000L;
    private static final Long SECOND_MODEL_ID = 2000L;
    private static final Long FIRST_MODEL_VERSION_ID = 1001L;
    private static final Long SECOND_MODEL_VERSION_ID = 2001L;
    private static final String MODEL_NAME = "model.pt";
    private static final String UPLOADER = "platform-run";
    private static final String TRAINER = "trainer";
    private static final String OTHER_TRAINER = "other-trainer";

    private ModelBO modelBO() {
        ModelBO bo = spy(new ModelBO());
        bo.accessBO = mock(ModelAccessBO.class);
        bo.modelVersionBO = mock(ModelVersionBO.class);
        bo.modelSubBO = mock(ModelSubBO.class);

        // each call creates the next model, with its first version
        doReturn(model(FIRST_MODEL_ID), model(SECOND_MODEL_ID)).when(bo).createInitial(APP_VERSION_ID, MODEL_NAME);
        when(bo.modelVersionBO.createInitial(FIRST_MODEL_ID, FIRST_EXPERIMENT_ID))
                .thenReturn(version(FIRST_MODEL_VERSION_ID, FIRST_MODEL_ID));
        when(bo.modelVersionBO.createInitial(SECOND_MODEL_ID, SECOND_EXPERIMENT_ID))
                .thenReturn(version(SECOND_MODEL_VERSION_ID, SECOND_MODEL_ID));
        when(bo.modelSubBO.update(any(), anyLong())).thenReturn(new ModelSubDTO());
        doReturn(new ModelDetailDTO()).when(bo).findByIdOwner(anyLong());
        return bo;
    }

    private static ModelDTO model(Long id) {
        ModelDTO model = new ModelDTO();
        model.setId(id);
        return model;
    }

    private static ModelVersionDTO version(Long id, Long modelId) {
        ModelVersionDTO version = new ModelVersionDTO();
        version.setId(id);
        version.setModelId(modelId);
        return version;
    }

    private static ModelSubDataDTO trainedModel() {
        ModelSubDataDTO data = new ModelSubDataDTO();
        data.setName(MODEL_NAME);
        return data;
    }

    @Test
    void newModelBelongsToTheTrainerNotTheToolDeveloper() {
        ModelBO bo = modelBO();
        ModelSubDataDTO data = trainedModel();

        bo.saveModel(APP_VERSION_ID, FIRST_EXPERIMENT_ID, APP_ID, data, UPLOADER, TRAINER);

        verify(bo.accessBO).createOwner(TRAINER, FIRST_MODEL_ID);
        verify(bo.accessBO, never()).create(anyLong(), anyLong());
        // the trained model goes into the new model's version, the file is kept as uploaded by the run
        verify(bo.modelSubBO).update(data, FIRST_MODEL_VERSION_ID);
        verify(bo.modelSubBO).addModelSubData(any(), eq(data), eq(UPLOADER));
        verify(bo).findByIdOwner(FIRST_MODEL_ID);
    }

    @Test
    void withoutTrainerTheToolDevelopersOwnTheModel() {
        ModelBO bo = modelBO();

        bo.saveModel(APP_VERSION_ID, FIRST_EXPERIMENT_ID, APP_ID, trainedModel(), UPLOADER, null);

        verify(bo.accessBO).create(APP_ID, FIRST_MODEL_ID);
        verify(bo.accessBO, never()).createOwner(anyString(), anyLong());
    }

    @Test
    void trainingsOfTheSameToolVersionGetModelsOfTheirOwn() {
        ModelBO bo = modelBO();
        ModelSubDataDTO first = trainedModel();
        ModelSubDataDTO second = trainedModel();

        bo.saveModel(APP_VERSION_ID, FIRST_EXPERIMENT_ID, APP_ID, first, UPLOADER, TRAINER);
        bo.saveModel(APP_VERSION_ID, SECOND_EXPERIMENT_ID, APP_ID, second, UPLOADER, OTHER_TRAINER);

        verify(bo, times(2)).createInitial(APP_VERSION_ID, MODEL_NAME);
        verify(bo.accessBO).createOwner(TRAINER, FIRST_MODEL_ID);
        verify(bo.accessBO).createOwner(OTHER_TRAINER, SECOND_MODEL_ID);
        verify(bo.accessBO, never()).createOwner(TRAINER, SECOND_MODEL_ID);
        verify(bo.accessBO, never()).createOwner(OTHER_TRAINER, FIRST_MODEL_ID);
        verify(bo.modelSubBO).update(first, FIRST_MODEL_VERSION_ID);
        verify(bo.modelSubBO).update(second, SECOND_MODEL_VERSION_ID);
    }
}
