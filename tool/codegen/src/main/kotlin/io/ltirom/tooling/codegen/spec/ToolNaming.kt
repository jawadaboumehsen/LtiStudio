package io.ltirom.tooling.codegen.spec

import io.ltirom.tooling.core.ToolId

internal fun toolPackageName(tool: String): String =
    if (tool == "7zz") "sevenzz" else tool.lowercase().replace("-", "").replace(".", "")

internal fun toolIdConstantName(tool: String): String =
    ToolId.fromLogicalNameOrNull(tool)?.name ?: tool.uppercase().replace("-", "_").replace(".", "_")

internal fun toolCliClassPrefix(tool: String): String =
    toolPackageName(tool).replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
