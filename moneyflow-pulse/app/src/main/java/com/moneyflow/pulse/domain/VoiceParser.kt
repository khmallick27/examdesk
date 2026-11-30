package com.moneyflow.pulse.domain

import com.moneyflow.pulse.data.TxType

data class VoiceResult(
    val amount: Long?,
    val type: String,
    /** Default category name to match against the user's categories */
    val category: String?,
    val merchant: String,
    val paymentMethod: String?,
    /** Things the user must confirm before saving (empty = confident) */
    val doubts: List<String>,
)

/** Parses spoken English, Hindi and Bengali money sentences. Speech engines usually emit digits, which we normalise. */
object VoiceParser {
    private val incomeWords = listOf(
        "received", "receive", "got", "earned", "credited", "salary", "income", "refund", "cashback", "interest",
        "मिले", "मिला", "मिली", "प्राप्त", "आए", "आया", "सैलरी", "वेतन", "तनख्वाह", "कमाए",
        "পেয়েছি", "পেলাম", "পেয়েছে", "এসেছে", "বেতন", "আয়", "জমা",
    )
    private val expenseWords = listOf(
        "spent", "spend", "paid", "pay", "bought", "buy", "purchased", "gave", "expense", "cost",
        "खर्च", "दिए", "दिया", "भुगतान", "खरीदा", "खरीदी", "खरीदे", "चुकाए",
        "খরচ", "দিয়েছি", "দিলাম", "কিনেছি", "কিনলাম", "কেনা", "পেমেন্ট",
    )

    /** keyword -> default category name (see Defaults) */
    private val categoryWords: List<Pair<List<String>, String>> = listOf(
        listOf("restaurant", "dinner", "lunch", "hotel", "cafe", "रेस्टोरेंट", "रेस्तरां", "होटल", "রেস্তোরাঁ", "রেস্টুরেন্ট", "হোটেল") to "Restaurants",
        listOf("grocery", "groceries", "vegetable", "vegetables", "kirana", "bazaar", "market", "किराना", "सब्जी", "राशन", "बाजार", "बाज़ार", "বাজার", "মুদি", "সবজি") to "Groceries",
        listOf("food", "snacks", "pizza", "burger", "swiggy", "zomato", "खाना", "নাশতা", "খাবার") to "Food",
        listOf("petrol", "diesel", "fuel", "पेट्रोल", "डीजल", "পেট্রোল", "ডিজেল", "তেল") to "Fuel",
        listOf("electricity", "electric bill", "power bill", "बिजली", "বিদ্যুৎ", "কারেন্ট") to "Electricity",
        listOf("internet", "wifi", "broadband", "इंटरनेट", "ইন্টারনেট") to "Internet",
        listOf("recharge", "mobile", "रिचार्ज", "রিচার্জ") to "Mobile Recharge",
        listOf("rent", "किराया", "ভাড়া") to "Rent",
        listOf("medicine", "medical", "doctor", "hospital", "pharmacy", "दवा", "दवाई", "डॉक्टर", "ওষুধ", "ডাক্তার") to "Medical",
        listOf("school", "college", "fees", "tuition", "books", "फीस", "स्कूल", "কলেজ", "ফি", "বই") to "Education",
        listOf("emi", "loan", "ईएमआई", "লোন") to "EMI",
        listOf("movie", "cinema", "netflix", "concert", "फिल्म", "সিনেমা") to "Entertainment",
        listOf("travel", "train", "bus", "taxi", "uber", "ola", "flight", "auto", "यात्रा", "टैक्सी", "ট্রেন", "বাস", "যাতায়াত") to "Travel",
        listOf("shopping", "clothes", "shirt", "shoes", "amazon", "flipkart", "कपड़े", "शॉपिंग", "জামা", "কেনাকাটা") to "Shopping",
        listOf("insurance", "premium", "बीमा", "বিমা") to "Insurance",
        listOf("salary", "सैलरी", "वेतन", "तनख्वाह", "বেতন") to "Salary",
        listOf("freelance", "freelancing", "project payment", "फ्रीलांस") to "Freelancing",
        listOf("business", "sales", "व्यापार", "ব্যবসা") to "Business",
        listOf("interest", "ब्याज", "সুদ") to "Interest",
        listOf("cashback", "कैशबैक", "ক্যাশব্যাক") to "Cashback",
        listOf("refund", "रिफंड", "ফেরত") to "Refund",
    )
    private val incomeCategories = setOf("Salary", "Freelancing", "Business", "Interest", "Cashback", "Refund")

    private val multipliers = mapOf(
        "hundred" to 100L, "sau" to 100L, "सौ" to 100L, "শো" to 100L, "শ" to 100L,
        "thousand" to 1000L, "k" to 1000L, "hazar" to 1000L, "hazaar" to 1000L, "हजार" to 1000L, "हज़ार" to 1000L, "হাজার" to 1000L,
        "lakh" to 100000L, "lac" to 100000L, "लाख" to 100000L, "লাখ" to 100000L, "লক্ষ" to 100000L,
        "crore" to 10000000L, "करोड़" to 10000000L, "কোটি" to 10000000L,
    )
    private val numberWords = mapOf(
        "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L, "five" to 5L, "six" to 6L, "seven" to 7L, "eight" to 8L, "nine" to 9L, "ten" to 10L,
        "twenty" to 20L, "fifty" to 50L, "एक" to 1L, "दो" to 2L, "तीन" to 3L, "चार" to 4L, "पांच" to 5L, "पाँच" to 5L, "दस" to 10L, "बीस" to 20L, "पचास" to 50L,
        "এক" to 1L, "দুই" to 2L, "তিন" to 3L, "চার" to 4L, "পাঁচ" to 5L, "দশ" to 10L, "কুড়ি" to 20L, "পঞ্চাশ" to 50L,
    )

    private val merchantRegex = Regex("""\b(?:at|to|from|in)\s+(?:the\s+)?([A-Za-z][A-Za-z&' ]{1,30}?)(?=\s+(?:for|on|today|yesterday|by|via|using|with|in|at)\b|[.,!?]|$)""", RegexOption.IGNORE_CASE)
    private val genericPlaces = setOf("restaurant", "a restaurant", "market", "shop", "store", "home", "office", "bank", "account", "cash", "upi", "salary")

    fun parse(input: String): VoiceResult {
        val text = Digits.normalize(input).replace(Regex("(?<=\\d),(?=\\d)"), "").trim()
        val lower = text.lowercase()
        val doubts = mutableListOf<String>()

        val amount = findAmount(lower)
        if (amount == null) doubts += "Amount not understood"

        val inc = incomeWords.filter { lower.contains(it) }
        val exp = expenseWords.filter { lower.contains(it) }
        val category = categoryWords.firstOrNull { (keys, _) -> keys.any { k -> containsWord(lower, k) } }?.second

        val type = when {
            lower.contains("refund") || lower.contains("रिफंड") || lower.contains("ফেরত") -> TxType.REFUND
            inc.isNotEmpty() && exp.isEmpty() -> TxType.INCOME
            exp.isNotEmpty() && inc.isEmpty() -> TxType.EXPENSE
            category != null && category in incomeCategories -> TxType.INCOME
            category != null -> TxType.EXPENSE
            else -> { doubts += "Could not tell if this is money spent or received"; TxType.EXPENSE }
        }
        if (inc.isNotEmpty() && exp.isNotEmpty()) doubts += "Both spending and receiving words heard"
        if (category == null) doubts += "Category not recognised"

        val merchant = merchantRegex.findAll(text).map { it.groupValues[1].trim() }
            .firstOrNull { it.lowercase() !in genericPlaces && categoryWords.none { (k, _) -> it.lowercase() in k } }
            ?.split(' ')?.joinToString(" ") { w -> w.replaceFirstChar { it.uppercase() } }.orEmpty()

        val method = when {
            Regex("""\bcash\b|नकद|कैश|নগদ|ক্যাশ""").containsMatchIn(lower) -> "Cash"
            Regex("""credit card|क्रेडिट कार्ड|ক্রেডিট কার্ড""").containsMatchIn(lower) -> "Credit Card"
            Regex("""\bcard\b|कार्ड|কার্ড""").containsMatchIn(lower) -> "Debit Card"
            Regex("""\bupi\b|phonepe|google pay|gpay|paytm|यूपीआई|ইউপিআই""").containsMatchIn(lower) -> "UPI"
            else -> null
        }
        return VoiceResult(amount, type, category, merchant, method, doubts)
    }

    private fun containsWord(lower: String, k: String): Boolean =
        if (k.all { it.code < 128 }) Regex("""\b${Regex.escape(k)}\b""").containsMatchIn(lower) else lower.contains(k)

    /** "1250", "1.5 lakh", "5 हजार", "৫ হাজার", "two thousand" */
    fun findAmount(lower: String): Long? {
        val tokens = lower.split(Regex("""[\s₹]+|(?<=\d)(?=[^\d.\s])""")).filter { it.isNotBlank() }
        var best: Long? = null
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i].trim('.', ',', '!', '?')
            val base: Double? = t.toDoubleOrNull() ?: numberWords[t]?.toDouble()
            if (base != null && base > 0) {
                var value = base
                var j = i + 1
                while (j < tokens.size) {
                    val m = multipliers[tokens[j].trim('.', ',')] ?: break
                    value *= m; j++
                }
                val paise = Math.round(value * 100)
                if (best == null || paise > best) best = paise // the largest number is almost always the amount, not a date
                i = j
            } else i++
        }
        return best
    }
}
