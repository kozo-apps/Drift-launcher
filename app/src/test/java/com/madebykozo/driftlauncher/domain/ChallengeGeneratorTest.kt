package com.madebykozo.driftlauncher.domain

import com.madebykozo.driftlauncher.model.ChallengeType
import com.madebykozo.driftlauncher.model.CodingMcqQuestion
import com.madebykozo.driftlauncher.model.MathQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class ChallengeGeneratorTest {

    @Test
    fun codingQuestionBank_hasSufficientSizeCoversFourLanguagesAndIsWellFormed() {
        val bank = ChallengeGenerator.codingQuestionBank
        assertTrue("Expected >= 28 coding questions, found ${bank.size}", bank.size >= 28)

        val pythonCount = bank.count { it.prompt.contains("Python", ignoreCase = true) }
        val cCount = bank.count { it.prompt.contains(" C ", ignoreCase = false) }
        val kotlinCount = bank.count { it.prompt.contains("Kotlin", ignoreCase = true) }
        val jsCount = bank.count { it.prompt.contains("JavaScript", ignoreCase = true) }

        assertTrue("Expected >= 7 Python questions, got $pythonCount", pythonCount >= 7)
        assertTrue("Expected >= 7 C questions, got $cCount", cCount >= 7)
        assertTrue("Expected >= 7 Kotlin questions, got $kotlinCount", kotlinCount >= 7)
        assertTrue("Expected >= 7 JavaScript questions, got $jsCount", jsCount >= 7)

        for ((index, q) in bank.withIndex()) {
            assertTrue("Question $index snippet blank", q.snippet.isNotBlank())
            assertTrue("Question $index prompt blank", q.prompt.isNotBlank())
            assertTrue("Question $index needs >= 4 options", q.options.size >= 4)
            assertTrue(
                "Question $index has blank option",
                q.options.all { it.isNotBlank() }
            )
            assertEquals(
                "Question $index has duplicate options",
                q.options.size,
                q.options.toSet().size
            )
            assertTrue(
                "Question $index correctIndex ${q.correctIndex} out of bounds",
                q.correctIndex in q.options.indices
            )
        }
    }

    @Test
    fun generate_respectsChallengeTypeModes() {
        val random = Random(2026)

        repeat(20) {
            assertTrue(ChallengeGenerator.generate(ChallengeType.MATH, random) is MathQuestion)
            assertTrue(ChallengeGenerator.generate(ChallengeType.CODING_MCQ, random) is CodingMcqQuestion)
        }

        var sawMath = false
        var sawCoding = false
        repeat(40) {
            when (ChallengeGenerator.generate(ChallengeType.RANDOM, random)) {
                is MathQuestion -> sawMath = true
                is CodingMcqQuestion -> sawCoding = true
            }
        }
        assertTrue("RANDOM should generate MathQuestion", sawMath)
        assertTrue("RANDOM should generate CodingMcqQuestion", sawCoding)
    }

    @Test
    fun generateMath_promptMatchesComputedAnswer() {
        val random = Random(77)
        val addRegex = Regex("""^(\d+) \+ (\d+) = \?$""")
        val subRegex = Regex("""^(\d+) − (\d+) = \?$""")
        val mulRegex = Regex("""^(\d+) × (\d+) = \?$""")
        val mulAddRegex = Regex("""^(\d+) × (\d+) \+ (\d+) = \?$""")
        val mulSubRegex = Regex("""^(\d+) × (\d+) − (\d+) = \?$""")

        repeat(100) {
            val q = ChallengeGenerator.generateMath(random)
            assertTrue("Math answer should be positive: ${q.prompt} -> ${q.answer}", q.answer > 0)

            val expected = when {
                addRegex.matches(q.prompt) -> {
                    val (a, b) = addRegex.find(q.prompt)!!.destructured
                    a.toInt() + b.toInt()
                }
                subRegex.matches(q.prompt) -> {
                    val (a, b) = subRegex.find(q.prompt)!!.destructured
                    a.toInt() - b.toInt()
                }
                mulRegex.matches(q.prompt) -> {
                    val (a, b) = mulRegex.find(q.prompt)!!.destructured
                    a.toInt() * b.toInt()
                }
                mulAddRegex.matches(q.prompt) -> {
                    val (a, b, c) = mulAddRegex.find(q.prompt)!!.destructured
                    a.toInt() * b.toInt() + c.toInt()
                }
                mulSubRegex.matches(q.prompt) -> {
                    val (a, b, c) = mulSubRegex.find(q.prompt)!!.destructured
                    a.toInt() * b.toInt() - c.toInt()
                }
                else -> throw AssertionError("Unexpected math prompt format: ${q.prompt}")
            }

            assertEquals("Mismatch for prompt '${q.prompt}'", expected, q.answer)
        }
    }

    @Test
    fun validateMathAnswer_handlesValidWhitespaceWrongAndMalformedInputs() {
        val q = MathQuestion(prompt = "17 × 4 − 9 = ?", answer = 59)

        assertTrue(ChallengeGenerator.validateMathAnswer(q, "59"))
        assertTrue(ChallengeGenerator.validateMathAnswer(q, "  59 \n\t "))
        assertFalse(ChallengeGenerator.validateMathAnswer(q, "58"))
        assertFalse(ChallengeGenerator.validateMathAnswer(q, ""))
        assertFalse(ChallengeGenerator.validateMathAnswer(q, "   "))
        assertFalse(ChallengeGenerator.validateMathAnswer(q, "fifty-nine"))
        assertFalse(ChallengeGenerator.validateMathAnswer(q, "59.0"))
        assertFalse(ChallengeGenerator.validateMathAnswer(q, "999999999999999999999"))
    }

    @Test
    fun validateCodingAnswer_handlesCorrectWrongAndOutOfBoundsIndices() {
        val q = ChallengeGenerator.codingQuestionBank.first()

        assertTrue(ChallengeGenerator.validateCodingAnswer(q, q.correctIndex))
        val wrongIndex = (q.correctIndex + 1) % q.options.size
        assertFalse(ChallengeGenerator.validateCodingAnswer(q, wrongIndex))
        assertFalse(ChallengeGenerator.validateCodingAnswer(q, -1))
        assertFalse(ChallengeGenerator.validateCodingAnswer(q, q.options.size))
        assertFalse(ChallengeGenerator.validateCodingAnswer(q, 999))
    }
}
