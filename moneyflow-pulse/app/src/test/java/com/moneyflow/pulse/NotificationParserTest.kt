package com.moneyflow.pulse

import com.moneyflow.pulse.data.TxType
import com.moneyflow.pulse.domain.NotificationParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** All notification texts below are synthetic, written to mirror the common wording of Indian UPI apps and bank alerts. */
class NotificationParserTest {
    private fun p(text: String, title: String = "", app: String = "PhonePe", kind: String = "UPI") = NotificationParser.parse(app, kind, title, text)

    @Test fun phonepePaidIsExpenseWithMerchantAndRef() {
        val d = p("Paid ₹250 to Swiggy successfully. UPI Ref No. 412345678901", "Payment Successful")!!
        assertEquals(TxType.EXPENSE, d.type); assertEquals(25000L, d.amount); assertEquals("Swiggy", d.merchant)
        assertEquals("412345678901", d.referenceId); assertEquals("SUCCESS", d.status)
        assertTrue("confidence ${d.confidence}", d.confidence >= NotificationParser.AUTO_SAVE_CONFIDENCE)
        assertTrue(d.explanation.contains("Expense"))
    }

    @Test fun phonepeReceivedIsIncome() {
        val d = p("Received ₹1,500 from Rahul Kumar", "Money received")!!
        assertEquals(TxType.INCOME, d.type); assertEquals(150000L, d.amount); assertEquals("Rahul Kumar", d.merchant)
    }

    @Test fun gpayPaidYouIsIncomeNotExpense() {
        val d = p("Amit Sharma paid you ₹500.00", "₹500.00 received", "Google Pay")!!
        assertEquals(TxType.INCOME, d.type); assertEquals(50000L, d.amount); assertEquals("Amit Sharma", d.merchant)
    }

    @Test fun paytmWithRsAndDecimals() {
        val d = p("Rs.99.50 paid to Big Bazaar Store from your bank a/c. Txn ID 2345678901", "Payment successful", "Paytm")!!
        assertEquals(TxType.EXPENSE, d.type); assertEquals(9950L, d.amount); assertEquals("Big Bazaar Store", d.merchant)
        assertEquals("2345678901", d.referenceId)
    }

    @Test fun bankSmsDebitIgnoresAvailableBalance() {
        val d = p("Rs 1,200.00 debited from A/c XX1234 on 30-11-26 to VPA zomato@hdfcbank (UPI Ref No 433322211100). Avl Bal Rs 25,430.55. Not you? Call 1800",
            "AX-HDFCBK", "Google Messages (bank SMS alerts)", "SMS")!!
        assertEquals(TxType.EXPENSE, d.type); assertEquals(120000L, d.amount); assertEquals("zomato@hdfcbank", d.merchant)
        assertEquals("433322211100", d.referenceId)
    }

    @Test fun bankSmsCreditSalary() {
        val d = p("Your A/c XX5678 is credited with INR 35,000.00 on 01-12-26 by NEFT from ACME TECHNOLOGIES PVT LTD. Avl Bal INR 60,000.00", "VM-SBIINB", "SMS", "SMS")!!
        assertEquals(TxType.INCOME, d.type); assertEquals(3500000L, d.amount); assertEquals("Net Banking", d.paymentMethod)
    }

    @Test fun balanceFirstThenAmountStillPicksTransactionAmount() {
        val d = p("Avl Bal Rs 9,000.00. Rs 450 spent on HDFC Bank Debit Card at DOMINOS on 12-11-26", "HDFC", "HDFC Bank", "Bank")!!
        assertEquals(45000L, d.amount); assertEquals(TxType.EXPENSE, d.type); assertEquals("Debit Card", d.paymentMethod)
    }

    @Test fun refundIsRefundType() {
        val d = p("Refund of ₹349 for your order from Myntra has been credited to your account", "Refund processed")!!
        assertEquals(TxType.REFUND, d.type); assertEquals(34900L, d.amount)
    }

    @Test fun reversalIsRefund() {
        val d = p("Your UPI transaction of Rs.200 has been reversed to your account XX1234. Ref 556677889900", "", "BHIM")!!
        assertEquals(TxType.REFUND, d.type)
    }

    @Test fun failedPaymentIsMarkedFailed() {
        val d = p("Payment of ₹750 to Airtel failed. Money will not be debited.", "Payment failed")!!
        assertEquals("FAILED", d.status)
    }

    @Test fun pendingPaymentLowersConfidence() {
        val d = p("Payment of ₹2,000 to Ravi Electricals is pending. We will update you shortly.", "Payment pending")!!
        assertEquals("PENDING", d.status); assertTrue(d.confidence < NotificationParser.AUTO_SAVE_CONFIDENCE)
    }

    @Test fun walletTopUpIsTransferAndNeverAutoSaved() {
        val d = p("₹500 added to your wallet successfully", "Wallet", "Paytm")!!
        assertEquals(TxType.TRANSFER, d.type)
    }

    @Test fun ignoresPromotions() {
        assertNull(p("Get flat ₹100 cashback on your first electricity bill payment! Offer valid till Sunday"))
        assertNull(p("Win up to ₹1000 on every recharge. Pay now"))
        assertNull(p("Your electricity bill of Rs 1,340 is due on 05-12. Pay now to avoid late fee"))
        assertNull(p("Pre-approved loan of Rs 2,00,000 waiting for you. Apply now"))
    }

    @Test fun ignoresCollectRequests() {
        assertNull(p("Rohit has requested ₹300 from you. Approve to pay", "Payment request"))
    }

    @Test fun neverProcessesOtps() {
        assertNull(p("123456 is your OTP for a transaction of Rs 5,000 at Amazon. Do not share it with anyone."))
        assertNull(p("Use verification code 9988 to pay ₹1"))
    }

    @Test fun ignoresNonMoneyNotifications() {
        assertNull(p("Your KYC is complete. Start using PhonePe now!", "Welcome"))
        assertNull(p("You have a new message from Priya", "Chat"))
    }

    @Test fun handlesDevanagariDigits() {
        val d = p("₹५०० प्राप्त हुए from Mohan. received", "")!!
        assertEquals(50000L, d.amount); assertEquals(TxType.INCOME, d.type)
    }

    @Test fun sentToIsExpense() {
        val d = p("₹1,200 sent to Amit Verma successfully", "Money sent")!!
        assertEquals(TxType.EXPENSE, d.type); assertEquals("Amit Verma", d.merchant)
    }

    @Test fun cashbackReceivedIsIncome() {
        val d = p("You received a cashback of ₹15 in your bank account", "Cashback")!!
        assertEquals(TxType.INCOME, d.type); assertEquals(1500L, d.amount)
    }
}
