package com.jarvisai.assistant.domain.brain

import org.junit.Assert.*
import org.junit.Test

class PlanningEngineTest {
    @Test fun plan_splits_goal() {
        val plan = PlanningEngine().plan("Do A and then Do B")
        assertEquals(2, plan.steps.size)
        assertEquals("Do A", plan.steps[0].description)
        assertEquals("Do B", plan.steps[1].description)
    }

    @Test fun can_execute_true_for_sequential_steps() {
        val plan = PlanningEngine().plan("A, B")
        assertTrue(PlanningEngine().canExecute(plan))
    }

    @Test fun can_execute_false_when_dependency_out_of_range() {
        val plan = ExecutionPlan("g", listOf(PlanStep(1, "A"), PlanStep(2, "B", dependencies = listOf(5))))
        assertEquals(false, PlanningEngine().canExecute(plan))
    }
}
