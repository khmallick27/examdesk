package com.moneyflow.pulse

import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.domain.VoiceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceParserTest {
    @Test fun englishRestaurant() {
        val r = VoiceParser.parse("Spent 450 rupees at a restaurant.")
        assertEquals(45000L, r.amount); assertEquals(TxType.EXPENSE, r.type); assertEquals("Restaurants", r.category); assertTrue(r.doubts.isEmpty())
    }
    @Test fun englishGroceriesWithComma() {
        val r = VoiceParser.parse("Bought groceries for 1,250 rupees.")
        assertEquals(125000L, r.amount); assertEquals(TxType.EXPENSE, r.type); assertEquals("Groceries", r.category)
    }
    @Test fun englishSalaryIncome() {
        val r = VoiceParser.parse("Received 35,000 rupees salary.")
        assertEquals(3500000L, r.amount); assertEquals(TxType.INCOME, r.type); assertEquals("Salary", r.category)
    }
    @Test fun englishMerchantAndCash() {
        val r = VoiceParser.parse("Paid 120 for petrol at Indian Oil in cash")
        assertEquals(12000L, r.amount); assertEquals("Fuel", r.category); assertEquals("Indian Oil", r.merchant); assertEquals("Cash", r.paymentMethod)
    }
    @Test fun bengaliMarket() {
        val r = VoiceParser.parse("আজ বাজারে ৫০০ টাকা খরচ করেছি।")
        assertEquals(50000L, r.amount); assertEquals(TxType.EXPENSE, r.type); assertEquals("Groceries", r.category)
    }
    @Test fun bengaliSalary() {
        val r = VoiceParser.parse("বেতন ৩৫ হাজার টাকা পেয়েছি")
        assertEquals(3500000L, r.amount); assertEquals(TxType.INCOME, r.type); assertEquals("Salary", r.category)
    }
    @Test fun hindiRestaurant() {
        val r = VoiceParser.parse("रेस्टोरेंट में 450 रुपये खर्च किए")
        assertEquals(45000L, r.amount); assertEquals(TxType.EXPENSE, r.type); assertEquals("Restaurants", r.category)
    }
    @Test fun hindiThousandsAndIncome() {
        val r = VoiceParser.parse("सैलरी के 40 हजार रुपये मिले")
        assertEquals(4000000L, r.amount); assertEquals(TxType.INCOME, r.type); assertEquals("Salary", r.category)
    }
    @Test fun hindiDevanagariDigits() {
        val r = VoiceParser.parse("बिजली का बिल ११५० रुपये भुगतान किया")
        assertEquals(115000L, r.amount); assertEquals("Electricity", r.category); assertEquals(TxType.EXPENSE, r.type)
    }
    @Test fun lakhMultiplier() { assertEquals(15000000L, VoiceParser.parse("received 1.5 lakh from business").amount) }
    @Test fun ambiguousAsksForConfirmation() {
        val r = VoiceParser.parse("five hundred something")
        assertEquals(50000L, r.amount)
        assertTrue(r.doubts.any { it.contains("spent or received") })
    }
    @Test fun missingAmountIsFlagged() {
        val r = VoiceParser.parse("spent at the market")
        assertEquals(null, r.amount); assertTrue(r.doubts.contains("Amount not understood"))
    }
}
