package com.eth3rain.customtailoring.ui.measure

/** 量体流程里不依赖 Android 的步骤规则，单独放出来方便单元测试。 */
object MeasureFlow {

    /** 进入流程时的起始步骤：记录里已经有照片，就直接去「选择照片」。 */
    fun startStep(existingPhotoCount: Int): MeasureStep =
        if (existingPhotoCount > 0) MeasureStep.PHOTOS else MeasureStep.GUIDE

    /**
     * 添加完照片后应处的步骤。
     * 在「拍摄要点」页选到了照片就直接进入「选择照片」，否则停在原地；
     * 其他步骤不受影响。
     */
    fun stepAfterPhotosAdded(current: MeasureStep, photoCount: Int): MeasureStep =
        if (photoCount > 0 && current == MeasureStep.GUIDE) MeasureStep.PHOTOS else current
}
