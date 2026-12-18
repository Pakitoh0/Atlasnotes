package com.atlasnotes.ui

import androidx.compose.runtime.mutableStateMapOf
import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.tools.Tool
import com.atlasnotes.settings.ProfilePen
import com.atlasnotes.settings.Settings
import com.atlasnotes.settings.ToolProfile

/**
 * What the owner sets on the Focus bar beyond the engine's own tool configs: the width of each of the
 * three quick sizes, and the tool profiles. One copy serves the note and the canvas bars; the editor
 * loads it from the settings and writes it back with them.
 */
object FocusKit {
    /** Width of a quick size, by `"<tool id>:<slot>"`. */
    val slots = mutableStateMapOf<String, Double>()

    /** Profiles the owner saved over the built-in ones, by profile id. */
    val saved = mutableStateMapOf<String, ToolProfile>()

    fun load(settings: Settings) {
        slots.clear(); slots.putAll(settings.sizeSlots)
        saved.clear(); saved.putAll(settings.profiles)
    }

    fun slotKey(tool: Tool, slot: Int) = "${tool.id}:$slot"

    fun profile(id: String): ToolProfile = saved[id] ?: BUILT_IN.getValue(id)

    private fun pen(hex: Int, width: Double) = ProfilePen(Rgba((hex shr 16) and 0xFF, (hex shr 8) and 0xFF, hex and 0xFF), width)

    /** The plan's five kinds of work, in the order the panel lists them. */
    val IDS = listOf("notes", "math", "engineering", "review", "focus")

    private val BUILT_IN: Map<String, ToolProfile> = mapOf(
        "notes" to ToolProfile(Tool.PEN, mapOf(Tool.PEN to pen(0x2F5FC0, 3.0), Tool.HIGHLIGHTER to pen(0xFFD54A, 16.0))),
        "math" to ToolProfile(Tool.TAPER, mapOf(Tool.TAPER to pen(0x1F2937, 3.0), Tool.PEN to pen(0xC62828, 3.0))),
        "engineering" to ToolProfile(Tool.PEN, mapOf(Tool.PEN to pen(0x111111, 2.0), Tool.DASHED to pen(0x455A64, 2.0))),
        "review" to ToolProfile(Tool.HIGHLIGHTER, mapOf(Tool.HIGHLIGHTER to pen(0x7BD389, 20.0), Tool.PEN to pen(0xC62828, 3.0))),
        "focus" to ToolProfile(Tool.PEN, mapOf(Tool.PEN to pen(0x263238, 4.0))),
    )
}
