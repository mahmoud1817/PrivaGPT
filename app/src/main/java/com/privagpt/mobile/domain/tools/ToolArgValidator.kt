package com.privagpt.mobile.domain.tools

import kotlin.math.roundToInt

/**
 * Validates and normalizes LLM-produced tool arguments against the registered parameter schema:
 * - rejects calls missing required arguments
 * - converts floats like "540.0" (common LLM output) into proper integers for coordinates/keycodes
 */
object ToolArgValidator {
    /** Compatibility is scoped to this known built-in parameter; never guess other args. */
    fun canonicalizeBuiltinArgs(tool: String?, args: Map<String, String>): Map<String, String> {
        if (tool != "launch_app") return args
        val alias = args["package_name"]?.trim() ?: return args
        val canonical = args["packageName"]?.trim()
        return when {
            canonical.isNullOrBlank() -> args.minus("package_name") + ("packageName" to alias)
            canonical == alias -> args.minus("package_name")
            else -> args.minus("package_name").minus("packageName") // conflict, required-argument validation refuses it
        }
    }


    fun normalize(specs: List<ToolParamSpec>, args: Map<String, String>): Result<Map<String, String>> {
        val out = args.mapValues { it.value.trim() }.toMutableMap()

        val missing = specs.filter { it.required && out[it.name].isNullOrBlank() }.map { it.name }
        if (missing.isNotEmpty()) {
            return Result.failure(IllegalArgumentException("Missing required argument(s): ${missing.joinToString()}"))
        }

        for (spec in specs) {
            if (spec.type != "integer") continue
            val value = out[spec.name] ?: continue
            if (value.isBlank()) {
                out.remove(spec.name)
                continue
            }
            val number = value.toDoubleOrNull()
                ?: return Result.failure(
                    IllegalArgumentException("Argument '${spec.name}' must be an integer (got '$value')")
                )
            out[spec.name] = number.roundToInt().toString()
        }
        return Result.success(out)
    }
}
