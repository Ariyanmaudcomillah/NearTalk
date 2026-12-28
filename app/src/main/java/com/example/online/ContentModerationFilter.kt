package com.example.online

data class ModerationResult(
    val isAllowed: Boolean,
    val violationType: String? = null, // "contact_blocked" or "spam_warning"
    val reason: String? = null,
)

object ContentModerationFilter {

    private val banglaDigits = mapOf(
        '০' to '0', '১' to '1', '২' to '2', '৩' to '3', '৪' to '4',
        '৫' to '5', '৬' to '6', '৭' to '7', '৮' to '8', '৯' to '9',
    )

    private val wordDigits = mapOf(
        "zero" to "0", "oh" to "0", "nil" to "0",
        "one" to "1", "two" to "2", "three" to "3", "four" to "4",
        "five" to "5", "six" to "6", "seven" to "7", "eight" to "8", "nine" to "9",
        "shunno" to "0", "ek" to "1", "dui" to "2", "tin" to "3", "char" to "4",
        "pach" to "5", "choy" to "6", "sat" to "7", "aat" to "8", "noy" to "9",
    )

    private val zeroWidthRegex = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]")
    private val repeatedCharRegex = Regex("(.)\\1{17,}", RegexOption.DOT_MATCHES_ALL)

    private val urlRegex = Regex(
        """\b(?:https?://|www\.)\S+|\b(?:wa\.me|t\.me|fb\.com|ig\.me|bit\.ly|tinyurl\.com|youtu\.be|discord\.gg|snapchat\.com|instagram\.com|facebook\.com|telegram\.me)\S*|\b[a-z0-9\-]+\.(?:com|net|org|io|me|gg|xyz|info|biz|co|bd|in|tv|app|link)\b(?:/\S*)?""",
        RegexOption.IGNORE_CASE,
    )

    private val emailRegex = Regex(
        """\b[a-z0-9._%+\-]+@[a-z0-9.\-]+\.[a-z]{2,}\b""",
        RegexOption.IGNORE_CASE,
    )

    private val handleRegex = Regex("""(?:^|\s)@[a-z0-9._]{3,32}\b""", RegexOption.IGNORE_CASE)

    private val socialAndContactPhrases = listOf(
        "whatsapp", "whats app", "whtsapp", "wp number", "telegram", "tele gram",
        "instagram", "insta id", "insta handle", "ig id", "ig handle",
        "facebook", "fb id", "fb link", "snapchat", "snap id",
        "discord", "viber", "signal app", "imo number", "imo id", "skype",
        "wechat", "line id", "tiktok", "tik tok", "dm me on", "add me on",
        "call me at", "text me at", "my number is", "phone number", "mobile number",
        "contact me", "message me on", "inbox me", "gmail", "yahoo mail",
        "নম্বর দাও", "নাম্বার দাও", "হোয়াটসঅ্যাপ", "ইমো", "টেলিগ্রাম", "ফেসবুক", "ইনস্টাগ্রাম",
    )

    private val harassmentPhrases = listOf(
        "kill yourself", "kys", "send nudes", "show boobs", "show body",
        "i will find you", "rape you", "die bitch", "fuck off idiot",
    )

    private val digitRunRegex = Regex("(?:\\d[\\s\\-._()]*){7,15}")

    fun check(rawMessage: String): ModerationResult {
        val cleaned = normalizeText(rawMessage)
        if (cleaned.isBlank()) {
            return ModerationResult(isAllowed = false, violationType = "spam_warning", reason = "Empty message")
        }

        // 18+ repeated identical characters spam
        val rawNoWs = rawMessage.replace(zeroWidthRegex, "")
        if (repeatedCharRegex.containsMatchIn(rawNoWs)) {
            return ModerationResult(
                isAllowed = false,
                violationType = "spam_warning",
                reason = "Repeated-character spam blocked (18+ identical characters)",
            )
        }

        // Email address check
        if (emailRegex.containsMatchIn(cleaned)) {
            return ModerationResult(
                isAllowed = false,
                violationType = "contact_blocked",
                reason = "Email address sharing is not allowed",
            )
        }

        // URLs & link shorteners check
        if (urlRegex.containsMatchIn(cleaned)) {
            return ModerationResult(
                isAllowed = false,
                violationType = "contact_blocked",
                reason = "Links and URLs are not allowed",
            )
        }

        // @handle check
        if (handleRegex.containsMatchIn(cleaned)) {
            return ModerationResult(
                isAllowed = false,
                violationType = "contact_blocked",
                reason = "Social handles (@username) are not allowed",
            )
        }

        // Social app names & contact phrases
        val matchedPhrase = socialAndContactPhrases.firstOrNull { phrase ->
            cleaned.contains(phrase)
        }
        if (matchedPhrase != null) {
            return ModerationResult(
                isAllowed = false,
                violationType = "contact_blocked",
                reason = "Contact/social media sharing blocked ($matchedPhrase)",
            )
        }

        // Harassment / abusive phrases
        val matchedAbuse = harassmentPhrases.firstOrNull { phrase ->
            cleaned.contains(phrase)
        }
        if (matchedAbuse != null) {
            return ModerationResult(
                isAllowed = false,
                violationType = "spam_warning",
                reason = "Abusive or harassing language is not allowed",
            )
        }

        // Phone number check (after Bangla + word-digit conversion)
        val digitsNormalized = convertWordAndBanglaDigits(cleaned)
        if (digitRunRegex.containsMatchIn(digitsNormalized)) {
            val denseDigits = digitsNormalized.filter { it.isDigit() }
            if (denseDigits.length in 7..15) {
                return ModerationResult(
                    isAllowed = false,
                    violationType = "contact_blocked",
                    reason = "Phone number sharing is not allowed",
                )
            }
            // Check each contiguous numeric match
            val hasPhone = digitRunRegex.findAll(digitsNormalized).any { match ->
                val count = match.value.count { it.isDigit() }
                count in 7..15
            }
            if (hasPhone) {
                return ModerationResult(
                    isAllowed = false,
                    violationType = "contact_blocked",
                    reason = "Phone number sharing is not allowed",
                )
            }
        }

        return ModerationResult(isAllowed = true)
    }

    internal fun normalizeText(input: String): String {
        var text = input.replace(zeroWidthRegex, "")
            .lowercase()
            .replace("[dot]", ".")
            .replace("(dot)", ".")
            .replace("[.]", ".")
            .replace("(.)", ".")
            .replace(" dot ", ".")
            .replace("[at]", "@")
            .replace("(at)", "@")
            .replace("[@]", "@")
            .replace("(@)", "@")
            .replace(" at ", "@")
            .replace(Regex("\\s+"), " ")
            .trim()
        val sb = StringBuilder(text.length)
        for (ch in text) {
            sb.append(banglaDigits[ch] ?: ch)
        }
        return sb.toString()
    }

    internal fun convertWordAndBanglaDigits(normalized: String): String {
        val tokens = normalized.split(Regex("([\\s,;:/]+)"))
        return tokens.joinToString(" ") { token ->
            val clean = token.trim('.', '-', '(', ')', '[', ']')
            wordDigits[clean] ?: token
        }
    }
}
