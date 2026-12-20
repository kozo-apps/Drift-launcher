package com.madebykozo.driftlauncher.domain

import com.madebykozo.driftlauncher.model.ChallengeQuestion
import com.madebykozo.driftlauncher.model.ChallengeType
import com.madebykozo.driftlauncher.model.CodingMcqQuestion
import com.madebykozo.driftlauncher.model.MathQuestion
import kotlin.random.Random

object ChallengeGenerator {

    val codingQuestionBank: List<CodingMcqQuestion> = listOf(
        // --- Python (8 questions) ---
        CodingMcqQuestion(
            snippet = "nums = [1, 2, 3, 4]\nprint(nums[1:3])",
            prompt = "What does this Python snippet print?",
            options = listOf("[1, 2]", "[2, 3]", "[2, 3, 4]", "[1, 2, 3]"),
            correctIndex = 1
        ),
        CodingMcqQuestion(
            snippet = "a = [1, 2]\nb = a\nb.append(3)\nprint(len(a))",
            prompt = "What does this Python snippet print?",
            options = listOf("2", "3", "4", "Error"),
            correctIndex = 1
        ),
        CodingMcqQuestion(
            snippet = "print(7 // 2, 7 % 2)",
            prompt = "What does this Python snippet print?",
            options = listOf("3.5 1", "3 2", "3 1", "4 1"),
            correctIndex = 2
        ),
        CodingMcqQuestion(
            snippet = "s = \"drift\"\nprint(s[::-1])",
            prompt = "What does this Python snippet print?",
            options = listOf("tfird", "drift", "trifd", "fird"),
            correctIndex = 0
        ),
        CodingMcqQuestion(
            snippet = "d = {\"a\": 1, \"b\": 2}\nprint(d.get(\"c\", 9))",
            prompt = "What does this Python snippet print?",
            options = listOf("None", "0", "KeyError", "9"),
            correctIndex = 3
        ),
        CodingMcqQuestion(
            snippet = "vals = [x * 2 for x in range(3)]\nprint(sum(vals))",
            prompt = "What does this Python snippet print?",
            options = listOf("6", "12", "4", "8"),
            correctIndex = 0
        ),
        CodingMcqQuestion(
            snippet = "def add(x, y=4):\n    return x + y\nprint(add(3))",
            prompt = "What does this Python snippet print?",
            options = listOf("3", "4", "7", "TypeError"),
            correctIndex = 2
        ),
        CodingMcqQuestion(
            snippet = "print(bool([]), bool([0]))",
            prompt = "What does this Python snippet print?",
            options = listOf("False False", "True True", "True False", "False True"),
            correctIndex = 3
        ),

        // --- C (8 questions) ---
        CodingMcqQuestion(
            snippet = "int a = 5, b = 2;\nprintf(\"%d\\n\", a / b);",
            prompt = "What does this C snippet print?",
            options = listOf("2.5", "2", "3", "1"),
            correctIndex = 1
        ),
        CodingMcqQuestion(
            snippet = "int x = 3;\nint y = ++x;\nprintf(\"%d %d\\n\", x, y);",
            prompt = "What does this C snippet print?",
            options = listOf("3 4", "4 3", "4 4", "3 3"),
            correctIndex = 2
        ),
        CodingMcqQuestion(
            snippet = "int arr[] = {10, 20, 30, 40};\nprintf(\"%d\\n\", *(arr + 2));",
            prompt = "What does this C snippet print?",
            options = listOf("30", "20", "12", "40"),
            correctIndex = 0
        ),
        CodingMcqQuestion(
            snippet = "int x = 5;\nprintf(\"%d\\n\", x << 1);",
            prompt = "What does this C snippet print?",
            options = listOf("6", "2", "15", "10"),
            correctIndex = 3
        ),
        CodingMcqQuestion(
            snippet = "int x = 4;\nint y = x++;\nprintf(\"%d %d\\n\", x, y);",
            prompt = "What does this C snippet print?",
            options = listOf("4 5", "5 4", "5 5", "4 4"),
            correctIndex = 1
        ),
        CodingMcqQuestion(
            snippet = "int s = 0;\nfor (int i = 1; i <= 4; i++) s += i;\nprintf(\"%d\\n\", s);",
            prompt = "What does this C snippet print?",
            options = listOf("6", "9", "10", "15"),
            correctIndex = 2
        ),
        CodingMcqQuestion(
            snippet = "int a = 6 & 3;\nprintf(\"%d\\n\", a);",
            prompt = "What does this C snippet print?",
            options = listOf("2", "7", "1", "0"),
            correctIndex = 0
        ),
        CodingMcqQuestion(
            snippet = "char s[] = \"hi\";\nprintf(\"%zu\\n\", sizeof(s));",
            prompt = "What does this C snippet print?",
            options = listOf("1", "2", "4", "3"),
            correctIndex = 3
        ),

        // --- Kotlin (8 questions) ---
        CodingMcqQuestion(
            snippet = "val list = listOf(1, 2, 3, 4)\nprintln(list.filter { it % 2 == 0 }.size)",
            prompt = "What does this Kotlin snippet print?",
            options = listOf("1", "2", "3", "4"),
            correctIndex = 1
        ),
        CodingMcqQuestion(
            snippet = "val name: String? = null\nprintln(name?.length ?: -1)",
            prompt = "What does this Kotlin snippet print?",
            options = listOf("null", "0", "-1", "NullPointerException"),
            correctIndex = 2
        ),
        CodingMcqQuestion(
            snippet = "val total = (1..4).sum()\nprintln(total)",
            prompt = "What does this Kotlin snippet print?",
            options = listOf("10", "6", "14", "4"),
            correctIndex = 0
        ),
        CodingMcqQuestion(
            snippet = "val map = mapOf(\"k\" to 5)\nprintln(map[\"z\"] ?: 0)",
            prompt = "What does this Kotlin snippet print?",
            options = listOf("5", "null", "Error", "0"),
            correctIndex = 3
        ),
        CodingMcqQuestion(
            snippet = "val nums = listOf(2, 4, 6)\nprintln(nums.map { it / 2 })",
            prompt = "What does this Kotlin snippet print?",
            options = listOf("[1, 2, 3]", "[2, 4, 6]", "[0, 2, 3]", "[1, 3, 5]"),
            correctIndex = 0
        ),
        CodingMcqQuestion(
            snippet = "val label = when (3) {\n    1, 2 -> \"low\"\n    in 3..5 -> \"mid\"\n    else -> \"high\"\n}\nprintln(label)",
            prompt = "What does this Kotlin snippet print?",
            options = listOf("low", "mid", "high", "3"),
            correctIndex = 1
        ),
        CodingMcqQuestion(
            snippet = "val word = \"kotlin\"\nprintln(word.take(3))",
            prompt = "What does this Kotlin snippet print?",
            options = listOf("lin", "kotl", "kot", "tli"),
            correctIndex = 2
        ),
        CodingMcqQuestion(
            snippet = "val unique = listOf(1, 2, 2, 3).toSet()\nprintln(unique.size)",
            prompt = "What does this Kotlin snippet print?",
            options = listOf("4", "2", "1", "3"),
            correctIndex = 3
        ),

        // --- JavaScript (8 questions) ---
        CodingMcqQuestion(
            snippet = "console.log(typeof null);",
            prompt = "What does this JavaScript snippet print?",
            options = listOf("null", "object", "undefined", "boolean"),
            correctIndex = 1
        ),
        CodingMcqQuestion(
            snippet = "console.log([1, 2, 3].map(x => x + 1).join(\"-\"));",
            prompt = "What does this JavaScript snippet print?",
            options = listOf("1-2-3", "2,3,4", "2-3-4", "1-3-4"),
            correctIndex = 2
        ),
        CodingMcqQuestion(
            snippet = "console.log(\"5\" + 2);",
            prompt = "What does this JavaScript snippet print?",
            options = listOf("52", "7", "NaN", "5 2"),
            correctIndex = 0
        ),
        CodingMcqQuestion(
            snippet = "console.log(\"5\" - 2);",
            prompt = "What does this JavaScript snippet print?",
            options = listOf("52", "NaN", "\"3\"", "3"),
            correctIndex = 3
        ),
        CodingMcqQuestion(
            snippet = "const [a, , c] = [10, 20, 30];\nconsole.log(a + c);",
            prompt = "What does this JavaScript snippet print?",
            options = listOf("30", "40", "50", "60"),
            correctIndex = 1
        ),
        CodingMcqQuestion(
            snippet = "console.log([1, 2, 3, 4].filter(n => n > 2).length);",
            prompt = "What does this JavaScript snippet print?",
            options = listOf("1", "3", "2", "4"),
            correctIndex = 2
        ),
        CodingMcqQuestion(
            snippet = "console.log(Boolean(\"\"), Boolean(\"0\"));",
            prompt = "What does this JavaScript snippet print?",
            options = listOf("false true", "false false", "true true", "true false"),
            correctIndex = 0
        ),
        CodingMcqQuestion(
            snippet = "const obj = { a: 1, b: 2 };\nconsole.log(Object.keys(obj).length);",
            prompt = "What does this JavaScript snippet print?",
            options = listOf("1", "3", "4", "2"),
            correctIndex = 3
        )
    )

    fun generate(type: ChallengeType, random: Random = Random.Default): ChallengeQuestion =
        when (type) {
            ChallengeType.MATH -> generateMath(random)
            ChallengeType.CODING_MCQ -> generateCodingMcq(random)
            ChallengeType.RANDOM ->
                if (random.nextBoolean()) generateMath(random) else generateCodingMcq(random)
        }

    fun generateMath(random: Random = Random.Default): MathQuestion =
        when (random.nextInt(4)) {
            0 -> {
                val a = random.nextInt(14, 90)
                val b = random.nextInt(13, 80)
                MathQuestion(prompt = "$a + $b = ?", answer = a + b)
            }

            1 -> {
                val a = random.nextInt(35, 99)
                val b = random.nextInt(12, a - 6)
                MathQuestion(prompt = "$a − $b = ?", answer = a - b)
            }

            2 -> {
                val a = random.nextInt(6, 20)
                val b = random.nextInt(4, 13)
                MathQuestion(prompt = "$a × $b = ?", answer = a * b)
            }

            else -> {
                val a = random.nextInt(4, 19)
                val b = random.nextInt(3, 10)
                val product = a * b
                if (random.nextBoolean()) {
                    val c = random.nextInt(3, 20)
                    MathQuestion(prompt = "$a × $b + $c = ?", answer = product + c)
                } else {
                    val maxSub = minOf(20, product)
                    val c = random.nextInt(2, maxSub)
                    MathQuestion(prompt = "$a × $b − $c = ?", answer = product - c)
                }
            }
        }

    fun generateCodingMcq(random: Random = Random.Default): CodingMcqQuestion =
        codingQuestionBank[random.nextInt(codingQuestionBank.size)]

    fun validateMathAnswer(question: MathQuestion, input: String): Boolean {
        val parsed = input.trim().toIntOrNull() ?: return false
        return parsed == question.answer
    }

    fun validateCodingAnswer(question: CodingMcqQuestion, selectedIndex: Int): Boolean =
        selectedIndex in question.options.indices && selectedIndex == question.correctIndex
}
