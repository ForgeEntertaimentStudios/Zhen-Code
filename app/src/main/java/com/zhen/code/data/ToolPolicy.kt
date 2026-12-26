package com.zhen.code.data

enum class ToolKind {
    READ_FILE,
    WRITE_FILE,
    DELETE_FILE,
    RUN_COMMAND,
}

enum class ToolPermission {
    ALLOW,
    ASK,
    DENY,
}

data class ToolDecision(
    val permitted: Boolean,
    val reason: String,
)

object ToolPolicy {
    fun decide(
        kind: ToolKind,
        workspaceAuthorized: Boolean,
        allowedPaths: List<String>,
        targetPath: String,
        destructiveApproved: Boolean = false,
    ): ToolDecision {
        if (!workspaceAuthorized) {
            return ToolDecision(false, "No hay un workspace autorizado.")
        }
        val normalizedTarget = targetPath.replace('\\', '/').trimEnd('/')
        val insideWorkspace = allowedPaths.any { root ->
            val normalizedRoot = root.replace('\\', '/').trimEnd('/')
            normalizedTarget == normalizedRoot || normalizedTarget.startsWith("$normalizedRoot/")
        }
        if (!insideWorkspace) {
            return ToolDecision(false, "La operación está fuera del workspace autorizado.")
        }
        if (targetPath.contains("../") || targetPath.contains("/..")) {
            return ToolDecision(false, "Las rutas con recorrido de directorios están prohibidas.")
        }
        if (kind == ToolKind.DELETE_FILE && !destructiveApproved) {
            return ToolDecision(false, "Se requiere aprobación explícita para eliminar archivos.")
        }
        if (kind == ToolKind.RUN_COMMAND) {
            return ToolDecision(false, "La ejecución de comandos requiere una implementación de shell aprobada por el dispositivo.")
        }
        return ToolDecision(true, "Operación autorizada dentro del workspace.")
    }
}
