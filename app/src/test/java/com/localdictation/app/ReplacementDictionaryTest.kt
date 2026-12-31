package com.localdictation.app

import org.junit.Assert.assertEquals
import org.junit.Test

class ReplacementDictionaryTest {
    private fun dictionary(vararg rules: Pair<String, String>) =
        ReplacementDictionary(rules.map { ReplacementRule(it.first, it.second) })

    @Test fun correctsCaseAndKeepsPunctuation() {
        assertEquals("¿GitLab? GitLab, GitLab.", dictionary("git lab" to "GitLab").apply("¿GIT LAB? Git lab, git lab."))
    }
    @Test fun avoidsPartialWords() {
        assertEquals("Redis redistribuir pre_redis redis2 Redis.", dictionary("redis" to "Redis").apply("redis redistribuir pre_redis redis2 redis."))
    }
    @Test fun respectsUnicodeBoundaries() {
        assertEquals("ñapi áapi API apiñ API.", dictionary("api" to "API").apply("ñapi áapi api apiñ api."))
    }
    @Test fun longestPhraseWins() {
        assertEquals("GitLab y Git.", dictionary("git" to "Git", "git lab" to "GitLab").apply("git lab y git."))
    }
    @Test fun doesNotCascade() {
        assertEquals("B C", dictionary("A" to "B", "B" to "C").apply("A B"))
    }
    @Test fun escapesLiteralPatternsAndReplacement() {
        assertEquals("C++ \$5\\path", dictionary("c++" to "C++", "cinco" to "\$5\\path").apply("c++ cinco"))
    }
    @Test fun disabledRuleIsIgnored() {
        assertEquals("git lab", ReplacementDictionary(listOf(ReplacementRule("git lab", "GitLab", false))).apply("git lab"))
    }
    @Test fun globalDisableLeavesOriginal() {
        assertEquals("git lab", ReplacementDictionary(listOf(ReplacementRule("git lab", "GitLab")), false).apply("git lab"))
    }
    @Test fun emptyDictionaryAndEmptyText() {
        assertEquals("Hola.", ReplacementDictionary(emptyList()).apply("Hola."))
        assertEquals("", dictionary("hola" to "Hola").apply(""))
    }
    @Test fun invalidRulesIgnored() {
        assertEquals("Hola.", dictionary("" to "test", "Hola" to "").apply("Hola."))
    }
    @Test fun accentedWordsMatchCaseButNotDifferentSpelling() {
        assertEquals("Faerûn Faerun", dictionary("faerún" to "Faerûn").apply("FAERÚN Faerun"))
    }
}
