package com.zhen.code.data

enum class AgentTaskStatus {
    PLANNED,
    RUNNING,
    WAITING_APPROVAL,
    COMPLETED,
    CANCELLED,
    FAILED,
}

data class AgentTask(
    val id: String,
    val title: String,
    val status: AgentTaskStatus,
    val detail: String = "",
)

class AgentTaskController {
    private val tasks = mutableListOf<AgentTask>()
    private var cancelled = false

    fun plan(title: String): AgentTask {
        val task = AgentTask(
            id = "task-${System.currentTimeMillis()}-${tasks.size}",
            title = title,
            status = AgentTaskStatus.PLANNED,
        )
        tasks += task
        return task
    }

    fun update(id: String, status: AgentTaskStatus, detail: String = ""): AgentTask? {
        val index = tasks.indexOfFirst { it.id == id }
        if (index < 0) return null
        val updated = tasks[index].copy(status = status, detail = detail)
        tasks[index] = updated
        return updated
    }

    fun cancel(id: String) {
        cancelled = true
        update(id, AgentTaskStatus.CANCELLED, "Cancelado por el usuario.")
    }

    fun snapshot(): List<AgentTask> = tasks.toList()
    fun isCancelled(): Boolean = cancelled
}
