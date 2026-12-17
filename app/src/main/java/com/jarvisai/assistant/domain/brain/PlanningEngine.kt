package com.jarvisai.assistant.domain.brain

data class PlanStep(
    val id: Int,
    val description: String,
    val dependencies: List<Int> = emptyList()
)

data class ExecutionPlan(
    val goal: String,
    val steps: List<PlanStep>
)

/** Builds a bounded, ordered execution plan from a goal. */
class PlanningEngine {
    fun plan(goal: String, maxSteps: Int = 5): ExecutionPlan {
        if (maxSteps <= 0) return ExecutionPlan(goal, emptyList())
        val parts = goal.split(Regex("\\s*(?:,|;|\\band\\b|\\bthen\\b)\\s*"), limit = maxSteps + 1)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val steps = parts.take(maxSteps).mapIndexed { index, description -> PlanStep(index + 1, description) }
        return ExecutionPlan(goal, steps)
    }

    /** True when every step's dependencies point at earlier steps. */
    fun canExecute(plan: ExecutionPlan): Boolean =
        plan.steps.all { step -> step.dependencies.all { dep -> dep in 0 until step.id - 1 } }
}
