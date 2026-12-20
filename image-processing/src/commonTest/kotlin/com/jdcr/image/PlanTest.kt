package com.jdcr.image

import kotlin.test.*

class PlanTest {
    @Test fun samplingRespectsCropAndActualDecoderSize() {
        ImageEdit(400, 300).withPlan(4000, 3000) {
            assertEquals(8, it.sampleSize)
            assertEquals(Plan(0, 0, 500, 375, 400, 300), it.sampled(4000, 3000, 500, 375))
            byteArrayOf(1)
        }
        ImageEdit(300, 300, centerCrop = true).withPlan(801, 4001) {
            assertEquals(2, it.sampleSize)
            assertEquals(Plan(0, 800, 401, 401, 300, 300), it.sampled(801, 4001, 401, 2001))
            byteArrayOf(1)
        }
    }

    @Test fun cropIsCenteredBeforeResize() {
        val edit = ImageEdit(100, 100, centerCrop = true)
        var seen: Plan? = null
        edit.withPlan(400, 200) { seen = it; byteArrayOf(1) }
        assertEquals(Plan(100, 0, 200, 200, 100, 100), seen)
        edit.withPlan(20, 40) { seen = it; byteArrayOf(1) }
        assertEquals(Plan(0, 10, 20, 20, 20, 20), seen)
    }

    @Test fun roundedCropDoesNotChangeOutputOrUpscaleSmallSources() {
        fun plan(w: Int, h: Int, maxW: Int, maxH: Int): Plan {
            ImageEdit(maxW, maxH, centerCrop = true).withPlan(w, h) { return it }
            fail("无效尺寸")
        }
        assertEquals(Plan(1156, 0, 1688, 3000, 1080, 1920), plan(4000, 3000, 1080, 1920))
        assertEquals(Plan(0, 1156, 3000, 1688, 1920, 1080), plan(3000, 4000, 1920, 1080))
        assertEquals(Plan(550, 0, 900, 1600, 900, 1600), plan(2000, 1600, 1080, 1920))
    }

    @Test fun guardsRunBeforeAllocation() {
        val edit = ImageEdit(64, 64)
        assertEquals(EditResult.Failure(EditFailure.TooLarge), edit.withPlan(6000, 4000) { fail() })
        assertEquals(EditResult.Failure(EditFailure.InvalidImage), edit.withPlan(0, 3) { fail() })
        assertEquals(EditResult.Failure(EditFailure.EncodeFailed), edit.withPlan(30, 30) { null })
    }

    @Test fun thinImageNeverRoundsToZero() {
        ImageEdit(10, 10).withPlan(15000, 1) {
            assertEquals(10, it.outW)
            assertEquals(1, it.outH)
            byteArrayOf(1)
        }
    }
}
