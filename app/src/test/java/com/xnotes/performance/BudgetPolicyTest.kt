package com.xnotes.performance

import org.junit.Assert.*
import org.junit.Test

class BudgetPolicyTest {
    @Test fun interactionYieldsToPressureAndRecoversAfterQuietPeriod() {
        val policy = BudgetPolicy()
        assertEquals(WorkBudget.BALANCED, policy.at(0))
        policy.interaction(10)
        assertEquals(WorkBudget.INTERACTIVE, policy.at(759))
        assertEquals(WorkBudget.BALANCED, policy.at(760))
        policy.pressure(800)
        policy.interaction(900)
        assertEquals(WorkBudget.SAVING, policy.at(910))
        policy.pressure(30000)
        assertEquals(WorkBudget.SAVING, policy.at(59999))
        assertEquals(WorkBudget.BALANCED, policy.at(60000))
    }

    @Test fun backgroundWorkIsBounded() {
        for (budget in WorkBudget.entries) {
            assertTrue(budget.chunk in 1..5000)
            assertTrue(budget.modelThreads in 1..4)
            assertTrue(budget.keepSeconds in 1..20)
        }
        assertTrue(WorkBudget.SAVING.keepSeconds < WorkBudget.BALANCED.keepSeconds)
        assertTrue(WorkBudget.INTERACTIVE.chunk < WorkBudget.BALANCED.chunk)
    }
}
