package com.privagpt.mobile.features.chat

import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Paths
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSourceEncodingTest {
    private val suspicious = Regex(
        """[\u0080-\u009f\ufffd]|[\u00C3\u00C2\u00D8\u00D9\u00D0\u00D1][\u0080-\u00BF\u0152\u0160\u0178\u2010-\u2027\u20ac\u2122]|\u00E2[\u0080-\u009f\u20ac]|\u00F0[\u0080-\u009f\u0178]|\u00EF\u00BB\u00BF"""
    )

    @Test fun targetsRemainStrictUtf8WithoutRawMojibake() {
        val root = generateSequence(Paths.get("").toAbsolutePath().normalize()) { it.parent }
            .first { Files.isRegularFile(it.resolve("app/src/main/AndroidManifest.xml")) }
        for (source in listOf(
            "app/src/main/java/com/privagpt/mobile/features/chat/ChatController.kt",
            "app/src/main/java/com/privagpt/mobile/features/chat/StoredChatAttachment.kt",
            "app/src/main/java/com/privagpt/mobile/features/filesqa/FilesQaController.kt",
        )) {
            val text = Charsets.UTF_8.newDecoder()
                .decode(ByteBuffer.wrap(Files.readAllBytes(root.resolve(source)))).toString()
            assertFalse("Unexpected UTF-8 BOM in $source", text.startsWith('\uFEFF'))
            assertFalse("Raw mojibake in $source", suspicious.containsMatchIn(text))
        }
    }

    @Test fun detectorRecognizesBrokenPaperclipButNotValidArabicOrEmoji() {
        assertTrue(suspicious.containsMatchIn("\u00f0\u009f\u0093\u008e"))
        assertTrue(suspicious.containsMatchIn("\u00f0\u0178\u201c\u017d"))
        assertFalse(suspicious.containsMatchIn("مرفق \uD83D\uDCCE"))
    }
}
