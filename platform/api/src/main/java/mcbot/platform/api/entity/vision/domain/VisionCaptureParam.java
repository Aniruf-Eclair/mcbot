package mcbot.platform.api.entity.vision.domain;

import lombok.Data;
import mcbot.platform.api.entity.vision.VisionFramePainter;
import lombok.EqualsAndHashCode;
import mcbot.common.aniruf.AnirufParam;
import mcbot.common.information.annotation.InfoParam;
import mcbot.common.information.enums.ParamTag;
import mcbot.platform.api.entity.EntityRef;

/** Exact output pixel dimensions, subject to the renderer's texture size and pixel budget. */
@Data
@EqualsAndHashCode(callSuper = true)
public final class VisionCaptureParam extends AnirufParam {
    @InfoParam({ParamTag.SUBJECT, ParamTag.REFERENCE})
    private final EntityRef observer;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer width;
    @InfoParam(ParamTag.CONSTRAINT)
    private final Integer height;
    @InfoParam(ParamTag.METADATA)
    private transient VisionFramePainter painter;
    @InfoParam(ParamTag.CONSTRAINT)
    private transient Integer deliverWidth;
    @InfoParam(ParamTag.CONSTRAINT)
    private transient Integer deliverHeight;
    @InfoParam(ParamTag.CONSTRAINT)
    private transient Integer referenceDeliverWidth;
    @InfoParam(ParamTag.CONSTRAINT)
    private transient Integer referenceDeliverHeight;
    @InfoParam(ParamTag.EVIDENCE)
    private transient VisionInventoryOverlay inventoryOverlay;
}
