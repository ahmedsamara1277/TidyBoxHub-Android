package com.tidyboxhub

import com.tidyboxhub.engine.HashingEngine
import com.tidyboxhub.model.RuleType
import com.tidyboxhub.model.SortingRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class HashingEngineTest {

    @Test
    fun fullContentHash_identicalPayloads_match() {
        val payload = "TidyBoxHub identical content".repeat(200).toByteArray()
        val a = HashingEngine.fullContentHash(ByteArrayInputStream(payload))
        val b = HashingEngine.fullContentHash(ByteArrayInputStream(payload))
        assertEquals(a, b)
    }

    @Test
    fun fullContentHash_differentPayloads_differ() {
        val a = HashingEngine.fullContentHash(ByteArrayInputStream("AAA".toByteArray()))
        val b = HashingEngine.fullContentHash(ByteArrayInputStream("BBB".toByteArray()))
        assertFalse(a == b)
    }

    @Test
    fun shortPathHash_lengthIs6() {
        assertEquals(6, HashingEngine.shortPathHash("Root/Folder/sample.pdf").length)
    }

    @Test
    fun dHash_andHamming_work() {
        val gradient = IntArray(72) { idx -> (idx % 9) * 28 }
        val same = IntArray(72) { idx -> (idx % 9) * 28 }
        val hashA = HashingEngine.computeDHashFromLuminance(gradient)
        val hashB = HashingEngine.computeDHashFromLuminance(same)
        assertEquals(0, HashingEngine.hammingDistance(hashA, hashB))
        assertEquals(100, HashingEngine.similarityPercent(hashA, hashB))
    }

    @Test
    fun customRules_arabicKeywords_match() {
        val rule = SortingRule(
            type = RuleType.FILENAME_KEYWORDS,
            rawValue = "عقد، هوية, حكم",
            targetFolder = "Legal_Docs"
        )
        assertTrue(rule.matches("عقد_إيجار.pdf", "Root/عقد_إيجار.pdf"))
        assertTrue(rule.matches("صورة_هوية.jpg", "Root/صورة_هوية.jpg"))
        assertFalse(rule.matches("vacation_photo.jpg", "Root/vacation_photo.jpg"))
    }

    @Test
    fun customRules_extensions_match() {
        val rule = SortingRule(
            type = RuleType.FILE_EXTENSIONS,
            rawValue = "pdf, .DOCX",
            targetFolder = "Documents"
        )
        assertTrue(rule.matches("Report.PDF", "Root/Report.PDF"))
        assertTrue(rule.matches("Contract.docx", "Root/Contract.docx"))
        assertFalse(rule.matches("image.png", "Root/image.png"))
    }
}
