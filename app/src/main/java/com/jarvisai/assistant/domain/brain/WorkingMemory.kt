package com.jarvisai.assistant.domain.brain

/** A short-term buffer of recent items; bounded by [capacity]. */
class WorkingMemory(private val capacity: Int = 50) {
    private val items = ArrayDeque<String>()

    fun add(item: String) {
        items.addLast(item)
        while (items.size > capacity) items.removeFirst()
    }

    fun snapshot(): List<String> = items.toList()

    fun clear() {
        items.clear()
    }
}
