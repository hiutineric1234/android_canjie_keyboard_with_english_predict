package com.cangjievoice.ime.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalEntryTest {
    private val address = PersonalEntry("work", "demo.mail+test@example.org")
    private val greeting = PersonalEntry("hello", "你好！")

    @Test fun validatesShortcutAndTextBounds() {
        for (shortcut in listOf("ab", "M.1_+-", "x".repeat(32))) {
            assertTrue(PersonalEntry(shortcut, "問").isValid)
        }
        for (shortcut in listOf("", "a", "@me", "a@b", " x", "a b", "中文", "x".repeat(33))) {
            assertFalse(PersonalEntry(shortcut, "short text").isValid)
        }
        assertTrue(PersonalEntry("abc", "文".repeat(254)).isValid)
        for (text in listOf("", " ", "x".repeat(255), "a\nb", "a\rb", "a\tb", "a\u0000b",
            "a\u007fb", "a\u2028b", "a\u2029b")) {
            assertFalse(PersonalEntry("abc", text).isValid)
        }
    }

    @Test fun validatesCommonAddressesIndependentlyOfShortcut() {
        for (email in listOf("a@b.co", "local_part-1+tag@sub.example.org", "o'neil@example.com",
            "x".repeat(64) + "@example.net")) {
            val entry = PersonalEntry("", email)
            assertTrue(entry.isEmail)
            assertTrue(entry.isValid)
            assertFalse(entry.copy(shortcut = "x").isValid)
        }
        for (email in listOf("a@local", "@example.org", "a b@example.org", "a@b.c", "a@b.123",
            "a..b@example.org", "a.@example.org", ".a@example.org", "a@-example.org", "a@example-.org",
            "a@ex_ample.org", "a@b@c.co", "a@example..org", "x".repeat(65) + "@example.org",
            "a@" + "x".repeat(64) + ".org")) {
            assertFalse(PersonalEntry("", email).isEmail)
            assertFalse(PersonalEntry("", email).isValid)
        }
    }

    @Test fun preservesTypedCaseAndMatchesEmailOrAlias() {
        for (prefix in listOf("De", "DEMO.", "Demo.Mail+Te", "demo.mail+test@EX", "Wo", "WoRK")) {
            val result = PersonalMatcher.match(listOf(address), "請寄去" + prefix, true)
            assertEquals(prefix, result?.prefix)
            assertEquals(listOf(address), result?.suggestions)
        }
        val noAlias = address.copy(shortcut = "")
        assertEquals(listOf(noAlias), PersonalMatcher.match(listOf(noAlias), "to: DE", true)?.suggestions)
    }

    @Test fun avoidsPartialWordsUrlsAndFinishedAddresses() {
        for (before in listOf("", "w", "work ", "network", "word.work", "x@work", "https://work",
            "https://example.org/work", "https://example.org?x=work", "work/", "name+work",
            "x".repeat(5000) + "work", address.text, address.text.uppercase())) {
            assertNull(PersonalMatcher.match(listOf(address), before, false))
        }
        assertNull(PersonalMatcher.match(listOf(PersonalEntry("abc", "abc")), "abc", false))
    }

    @Test fun ordinaryTextNeedsShortcutAndNeverAppearsInEmailOnlyMode() {
        val phrase = PersonalEntry("mail", "Hello there")
        assertNull(PersonalMatcher.match(listOf(phrase), "hello", false))
        assertNull(PersonalMatcher.match(listOf(greeting), "hel", true))
        assertNull(PersonalMatcher.match(listOf(greeting.copy(text = "a\nb")), "hel", false))
        assertEquals(listOf(greeting), PersonalMatcher.match(listOf(greeting), "hi,HE", false)?.suggestions)
    }

    @Test fun exactAliasesWinAndLimitAppliesAfterDeduplication() {
        val byAddress = PersonalEntry("", "me@example.org")
        val partial = PersonalEntry("memo", "first")
        val exact = PersonalEntry("ME", "second")
        val bestAlias = PersonalEntry("me", "ME@example.org")
        val another = PersonalEntry("meet", "third")
        val entries = listOf(byAddress, partial, exact, bestAlias, another, partial,
            PersonalEntry("mel", "fourth"), PersonalEntry("mel", "fifth"))
        val results = PersonalMatcher.match(entries, "me", false)
        assertEquals(listOf(exact, bestAlias, partial, another, entries[6]), results?.suggestions)
        assertEquals(listOf(bestAlias), PersonalMatcher.match(entries, "me", true)?.suggestions)
    }
}
