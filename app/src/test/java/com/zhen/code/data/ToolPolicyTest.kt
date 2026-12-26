package com.zhen.code.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolPolicyTest {
    @Test
    fun `allows file read inside workspace`() {
        val decision = ToolPolicy.decide(
            kind = ToolKind.READ_FILE,
            workspaceAuthorized = true,
            allowedPaths = listOf("/storage/emulated/0/Projects/Zhen"),
            targetPath = "/storage/emulated/0/Projects/Zhen/src/Main.kt",
        )
        assertTrue(decision.permitted)
    }

    @Test
    fun `rejects file read outside workspace`() {
        val decision = ToolPolicy.decide(
            kind = ToolKind.READ_FILE,
            workspaceAuthorized = true,
            allowedPaths = listOf("/storage/emulated/0/Projects/Zhen"),
            targetPath = "/storage/emulated/0/Android/data/com.zhen.code",
        )
        assertFalse(decision.permitted)
    }

    @Test
    fun `requires approval for destructive operation`() {
        val decision = ToolPolicy.decide(
            kind = ToolKind.DELETE_FILE,
            workspaceAuthorized = true,
            allowedPaths = listOf("/workspace"),
            targetPath = "/workspace/old.txt",
        )
        assertFalse(decision.permitted)
    }

    @Test
    fun `rejects directory traversal`() {
        val decision = ToolPolicy.decide(
            kind = ToolKind.READ_FILE,
            workspaceAuthorized = true,
            allowedPaths = listOf("/workspace"),
            targetPath = "/workspace/../private.txt",
        )
        assertFalse(decision.permitted)
    }

    @Test
    fun `does not claim command execution in this build`() {
        val decision = ToolPolicy.decide(
            kind = ToolKind.RUN_COMMAND,
            workspaceAuthorized = true,
            allowedPaths = listOf("/workspace"),
            targetPath = "/workspace",
            destructiveApproved = true,
        )
        assertFalse(decision.permitted)
    }
}
