package com.atlasnotes.settings

import com.atlasnotes.core.model.Rgba
import com.atlasnotes.core.tools.Tool
import org.json.JSONArray
import org.json.JSONObject

/** What one ink tool is set to in a [ToolProfile]: its own colour (null follows the toolbar) and its width. */
data class ProfilePen(val color: Rgba?, val width: Double)

/** A named set of pens for a kind of work: the tool to arm, and the colour and width of each pen it sets. */
data class ToolProfile(val tool: Tool, val pens: Map<Tool, ProfilePen>) {
    fun toJson(): JSONObject = JSONObject()
        .put("tool", tool.id)
        .put("pens", JSONObject().apply {
            pens.forEach { (t, p) ->
                put(t.id, JSONObject().put("width", p.width).apply { p.color?.let { put("color", JSONArray().put(it.r).put(it.g).put(it.b).put(it.a)) } })
            }
        })

    companion object {
        fun fromJson(o: JSONObject): ToolProfile? {
            val tool = Tool.fromId(o.optString("tool", "")) ?: return null
            val pensJson = o.optJSONObject("pens") ?: return null
            val pens = pensJson.keys().asSequence().mapNotNull { id ->
                val t = Tool.fromId(id) ?: return@mapNotNull null
                val p = pensJson.optJSONObject(id) ?: return@mapNotNull null
                val c = p.optJSONArray("color")?.takeIf { it.length() >= 3 }?.let { Rgba(it.optInt(0), it.optInt(1), it.optInt(2), it.optInt(3, 255)) }
                t to ProfilePen(c, p.optDouble("width", 3.0).coerceAtLeast(1.0))
            }.toMap()
            return ToolProfile(tool, pens)
        }
    }
}
