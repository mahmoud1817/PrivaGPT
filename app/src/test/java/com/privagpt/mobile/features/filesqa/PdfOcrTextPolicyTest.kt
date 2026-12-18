package com.privagpt.mobile.features.filesqa

import org.junit.Assert.*
import org.junit.Test

class PdfOcrTextPolicyTest {
    @Test fun sparseAndMixedPagesQualify() {
        assertTrue(needsPdfBodyOcr(emptyList()))
        assertTrue(needsPdfBodyOcr(listOf("٣٧")))
        assertTrue(needsPdfBodyOcr(listOf("عقد الضمان", "١٢")))
        assertTrue(needsPdfBodyOcr(listOf("Warranty agreement")))
        assertFalse(needsPdfBodyOcr(listOf("مدة الضمان الإجمالية سبعة أشهر من تاريخ تسليم الجهاز للمستهلك.")))
        assertFalse(needsPdfBodyOcr(listOf("The appliance warranty lasts seven months after delivery.")))
    }

    @Test fun nativeHeaderIsPreservedAndUnseenBilingualBodyIsAdded() {
        assertEquals("٣٧\nمدة الضمان سبعة أشهر.\nWarranty lasts seven months.",
            newPdfOcrBody(listOf("عَقْد الضمان", "٣٧"),
                "عقد الضمان\n٣٧\nمدة الضمان سبعة أشهر.\nWarranty lasts seven months.\nمدة الضمان سبعة أشهر."))
        assertEquals("3", newPdfOcrBody(listOf("عقد الضمان"), "عقد الضمان\n3\n???"))
    }

    @Test fun retainsShortAndRepeatedNumericCellsWithoutGeometry() {
        assertEquals("٣٧\n45,000\n2026-12-15\n٠٠٧\n٢٥٠\n٢٥٠",
            newPdfOcrBody(listOf("إشعار الضمانة"), "اشعار الضمانه\n٣٧\n45,000\n2026-12-15\n٠٠٧\n٢٥٠\n٢٥٠"))
    }
}
