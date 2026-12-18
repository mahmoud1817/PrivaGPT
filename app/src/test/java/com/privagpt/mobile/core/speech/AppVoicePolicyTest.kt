package com.privagpt.mobile.core.speech

import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class AppVoicePolicyTest {
    private val en = Locale.US
    private val male = AppVoiceOption("en-male-1", en, 300, false, setOf("gender=male"))
    private val unknown = AppVoiceOption("en-x-opaque", en, 500, false)

    @Test fun prefersVerifiedMaleButHonorsAuditionedChoice() {
        assertEquals(male, AppVoicePolicy.select(listOf(unknown, male), en, null))
        assertEquals(unknown, AppVoicePolicy.select(listOf(male, unknown), en, unknown.id))
        assertFalse(AppVoicePolicy.explicitlyMale(unknown.copy(id = "en-male-looking")))
        assertFalse(AppVoicePolicy.explicitlyMale(unknown.copy(features = setOf("supports-male-variants"))))
        assertFalse(AppVoicePolicy.explicitlyMale(male.copy(features = setOf("gender=male", "engine.gender=female"))))
    }

    @Test fun neverFallsBackToNetworkMissingOrWrongLanguage() {
        val list = listOf(male.copy(needsNetwork = true), unknown.copy(features = setOf("notInstalled")),
            unknown.copy(locale = Locale.forLanguageTag("ar")))
        assertNull(AppVoicePolicy.select(list, en, male.id))
    }

    @Test fun savedExplicitlyFemaleVoiceCannotOverrideTheNewPolicy() {
        val female = unknown.copy(id = "female-voice", features = setOf("engine.gender=female"))
        assertEquals(male, AppVoicePolicy.select(listOf(female, male), en, female.id))
        assertNull(AppVoicePolicy.select(listOf(female), en, null))
    }

    @Test fun skipsNetworkOnlyFeatureAndContradictoryGender() {
        val network = male.copy(features = setOf("gender=male", "networkTts"))
        val conflicting = male.copy(features = setOf("gender=male", "engine.gender=female"))
        assertNull(AppVoicePolicy.select(listOf(network, conflicting), en, null))
        val embedded = network.copy(features = network.features + "embeddedTts")
        assertEquals(embedded, AppVoicePolicy.select(listOf(embedded), en, null))
    }

    @Test fun genericArabicAndEgyptianRequestsUseTheSameDefaultWhenAvailable() {
        val egypt = male.copy(locale = Locale.forLanguageTag("ar-EG"), id = "eg")
        val general = male.copy(locale = Locale.forLanguageTag("ar"), id = "ar")
        for (request in listOf(egypt.locale, general.locale)) {
            assertEquals(egypt, AppVoicePolicy.select(listOf(egypt, general), request, null))
            assertEquals(general, AppVoicePolicy.select(listOf(egypt, general), request, general.id))
        }
    }

    @Test fun untaggedVoiceIsNeverPickedWithoutAnExplicitUserChoice() {
        assertNull(AppVoicePolicy.select(listOf(unknown), en, null))
        assertNull(AppVoicePolicy.select(listOf(unknown), en, "missing-voice"))
        assertEquals(unknown, AppVoicePolicy.options(listOf(unknown), en).single())
        assertEquals(unknown, AppVoicePolicy.select(listOf(unknown), en, unknown.id))
    }

    @Test fun clearPaceRespectsReaderSpeedAndRejectsInvalidRates() {
        assertEquals(0.95f, AppVoicePolicy.rate(1f), 0.001f)
        assertEquals(1.9f, AppVoicePolicy.rate(2f), 0.001f)
        assertEquals(0.95f, AppVoicePolicy.rate(Float.NaN), 0.001f)
        assertEquals(0.475f, AppVoicePolicy.rate(0f), 0.001f)
    }
}
