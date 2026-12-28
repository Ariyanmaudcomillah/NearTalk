package com.example.online

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentModerationFilterTest {

    @Test
    fun allowsNormalMessages() {
        assertTrue(ContentModerationFilter.check("Hello, how are you today?").isAllowed)
        assertTrue(ContentModerationFilter.check("আজকে আবহাওয়া বেশ ভালো").isAllowed)
    }

    @Test
    fun blocksBanglaDigitsPhoneNumber() {
        val res = ContentModerationFilter.check("আমার নম্বর ০১৭১২৩৪৫৬৭৮")
        assertFalse(res.isAllowed)
        assertEquals("contact_blocked", res.violationType)
    }

    @Test
    fun blocksEnglishWordDigitsPhoneNumber() {
        val res = ContentModerationFilter.check("call zero one seven one two three four five six")
        assertFalse(res.isAllowed)
        assertEquals("contact_blocked", res.violationType)
    }

    @Test
    fun blocksObfuscatedEmailAndUrls() {
        assertFalse(ContentModerationFilter.check("mail me at alice [at] gmail [dot] com").isAllowed)
        assertFalse(ContentModerationFilter.check("visit wa.me/12345").isAllowed)
        assertFalse(ContentModerationFilter.check("check bit.ly/abcde").isAllowed)
    }

    @Test
    fun blocksSocialHandlesAndRepeatedCharSpam() {
        assertFalse(ContentModerationFilter.check("add me @cool_user").isAllowed)
        assertFalse(ContentModerationFilter.check("whatsapp me later").isAllowed)
        val spam = ContentModerationFilter.check("aaaaaaaaaaaaaaaaaa")
        assertFalse(spam.isAllowed)
        assertEquals("spam_warning", spam.violationType)
    }
}
