package com.privagpt.mobile.features.filesqa

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FilesQaEvidenceTest {
    private val excerpts = listOf("رمز الطلب هو قمر\nأزرق.", "The allowance is 250 units.")

    @Test fun acceptsVerbatimArabicAndSelectedEnglishQuote() {
        assertEquals(FilesQaEvidence.Quote(0, "قمر أزرق"), FilesQaEvidence.verify("[S1] قمر أزرق", excerpts))
        assertEquals(FilesQaEvidence.Quote(1, "250 units"), FilesQaEvidence.verify("[S2]\n250 units", excerpts))
    }

    @Test fun rejectsWrongSourceFabricationAndUnselectedExcerpt() {
        assertNull(FilesQaEvidence.verify("[S1] 250 units", excerpts))
        assertNull(FilesQaEvidence.verify("[S2] 300 units", excerpts))
        assertNull(FilesQaEvidence.verify("[S3] secret token", excerpts))
    }

    @Test fun rejectsAbstentionPartialTokenAndAdditionalUnsupportedClaims() {
        assertNull(FilesQaEvidence.verify("NOT_FOUND", excerpts))
        assertNull(FilesQaEvidence.verify("[S2] 25", excerpts))
        assertNull(FilesQaEvidence.verify("[S1] مر أز", excerpts))
        assertNull(FilesQaEvidence.verify("[S2] 250 units. Plus a bonus.", excerpts))
    }
}
