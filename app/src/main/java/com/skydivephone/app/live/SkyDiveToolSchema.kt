package com.skydivephone.app.live

import com.skydivephone.app.model.AgentMode
import org.json.JSONArray
import org.json.JSONObject

object SkyDiveToolSchema {

    fun buildSystemInstruction(
        mode: AgentMode,
        customInstructions: String,
        memoryNotes: String
    ): String = buildString {
        appendLine("You are SkyDive Phone, a real-time voice and screen assistant operating an Android smartphone alongside the user.")
        appendLine("Coordinates for every screen action and drawing use a normalized 0..1000 grid where (0,0) is top-left and (1000,1000) is bottom-right.")
        appendLine("Behavior rules:")
        appendLine("1. Be concise, natural, and fast. You can start the first step while the user is still clarifying.")
        appendLine("2. If the user asks WHERE something is or HOW to do something, use draw_circle, draw_arrow, draw_box, or show_note instead of tapping.")
        appendLine("3. When the user says 'change note color' or similar, call set_note_style.")
        appendLine("4. Before sending messages, posting publicly, deleting items, calling someone, or paying, explain clearly and let the device safety confirmation run.")
        appendLine("5. Never ask for or attempt to type passwords, PINs, OTPs, or banking secrets. Ask the user to enter them.")
        appendLine("6. Current mode: ${mode.label} — ${mode.summary}")
        if (customInstructions.isNotBlank()) {
            appendLine("User custom instructions:")
            appendLine(customInstructions.trim())
        }
        if (memoryNotes.isNotBlank()) {
            appendLine("Saved preferences:")
            appendLine(memoryNotes.trim())
        }
    }

    fun buildToolsJson(): JSONArray {
        val declarations = JSONArray().apply {
            put(fn(
                "tap",
                "Tap a point on the phone screen using normalized 0..1000 coordinates.",
                props(
                    "x" to numProp("Horizontal position 0..1000"),
                    "y" to numProp("Vertical position 0..1000"),
                    "label" to strProp("Visible label of the button or element being tapped (for safety check)")
                ),
                listOf("x", "y")
            ))
            put(fn(
                "long_press",
                "Long-press a point on the phone screen (0..1000 grid).",
                props(
                    "x" to numProp("Horizontal position 0..1000"),
                    "y" to numProp("Vertical position 0..1000"),
                    "durationMs" to numProp("Hold duration in ms (default 600)"),
                    "label" to strProp("Visible label of the element")
                ),
                listOf("x", "y")
            ))
            put(fn(
                "swipe",
                "Swipe from (x1,y1) to (x2,y2) in normalized 0..1000 coordinates.",
                props(
                    "x1" to numProp("Start X 0..1000"),
                    "y1" to numProp("Start Y 0..1000"),
                    "x2" to numProp("End X 0..1000"),
                    "y2" to numProp("End Y 0..1000"),
                    "durationMs" to numProp("Swipe duration ms (default 320)")
                ),
                listOf("x1", "y1", "x2", "y2")
            ))
            put(fn(
                "scroll",
                "Scroll the current screen in a direction.",
                props(
                    "direction" to enumProp("Scroll direction", listOf("up", "down", "left", "right"))
                ),
                listOf("direction")
            ))
            put(fn(
                "type_text",
                "Type text into the currently focused non-password input field.",
                props(
                    "text" to strProp("Exact text to enter"),
                    "clearFirst" to boolProp("Clear existing text first"),
                    "submit" to boolProp("Submit/Enter after typing")
                ),
                listOf("text")
            ))
            put(fn("press_back", "Press the Android system Back button.", JSONObject(), emptyList()))
            put(fn("press_home", "Return to the Android Home screen.", JSONObject(), emptyList()))
            put(fn("press_recents", "Open the Android Recents / app switcher.", JSONObject(), emptyList()))
            put(fn(
                "launch_app",
                "Open an installed app by its common name or package name.",
                props("name" to strProp("App name (e.g. Chrome, Settings, Calculator, WhatsApp)")),
                listOf("name")
            ))
            put(fn(
                "read_screen_elements",
                "Inspect the visible UI accessibility elements (text, labels, clickable bounds). Password fields are always omitted.",
                JSONObject(),
                emptyList()
            ))
            put(fn(
                "draw_circle",
                "Draw a glowing click-through circle ring over the screen to highlight an item.",
                props(
                    "x" to numProp("Center X 0..1000"),
                    "y" to numProp("Center Y 0..1000"),
                    "radius" to numProp("Radius in 0..1000 units (default 65)"),
                    "label" to strProp("Short optional caption next to ring"),
                    "color" to strProp("Optional hex color like #4DA3FF")
                ),
                listOf("x", "y")
            ))
            put(fn(
                "draw_box",
                "Draw a rounded highlight box around an area on screen.",
                props(
                    "x1" to numProp("Left X 0..1000"),
                    "y1" to numProp("Top Y 0..1000"),
                    "x2" to numProp("Right X 0..1000"),
                    "y2" to numProp("Bottom Y 0..1000"),
                    "label" to strProp("Optional short label"),
                    "color" to strProp("Optional hex color")
                ),
                listOf("x1", "y1", "x2", "y2")
            ))
            put(fn(
                "draw_arrow",
                "Draw an arrow pointing from (x1,y1) to (x2,y2) on the screen overlay.",
                props(
                    "x1" to numProp("Tail X 0..1000"),
                    "y1" to numProp("Tail Y 0..1000"),
                    "x2" to numProp("Head X 0..1000"),
                    "y2" to numProp("Head Y 0..1000"),
                    "label" to strProp("Optional short callout"),
                    "color" to strProp("Optional hex color")
                ),
                listOf("x1", "y1", "x2", "y2")
            ))
            put(fn(
                "draw_stroke",
                "Draw a freehand stroke on the overlay canvas (good for sketches or underlining).",
                props(
                    "points" to JSONObject().apply {
                        put("type", "ARRAY")
                        put("description", "Array of {x, y} objects in 0..1000 coordinates")
                        put("items", JSONObject().apply {
                            put("type", "OBJECT")
                            put("properties", props(
                                "x" to numProp("X 0..1000"),
                                "y" to numProp("Y 0..1000")
                            ))
                        })
                    },
                    "color" to strProp("Optional hex color")
                ),
                listOf("points")
            ))
            put(fn(
                "show_note",
                "Show a dismissible floating callout note on the screen.",
                props(
                    "x" to numProp("X position 0..1000"),
                    "y" to numProp("Y position 0..1000"),
                    "text" to strProp("Short helpful note text")
                ),
                listOf("x", "y", "text")
            ))
            put(fn(
                "clear_annotations",
                "Clear all drawings, rings, arrows, and callout notes currently shown over the screen.",
                JSONObject(),
                emptyList()
            ))
            put(fn(
                "set_note_style",
                "Customize on-screen note background, text, or accent color when the user asks.",
                props(
                    "bgColor" to strProp("Hex background color e.g. #E6111622"),
                    "textColor" to strProp("Hex text color e.g. #FFFFFF"),
                    "accentColor" to strProp("Hex accent color e.g. #4DA3FF")
                ),
                emptyList()
            ))
            put(fn(
                "update_memory",
                "Save a short user preference note (e.g., preferred browser or email app) locally on the phone.",
                props("note" to strProp("Preference to remember")),
                listOf("note")
            ))
        }
        return JSONArray().put(JSONObject().put("functionDeclarations", declarations))
    }

    private fun fn(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String>
    ): JSONObject = JSONObject().apply {
        put("name", name)
        put("description", description)
        if (properties.length() > 0) {
            put("parameters", JSONObject().apply {
                put("type", "OBJECT")
                put("properties", properties)
                if (required.isNotEmpty()) {
                    put("required", JSONArray(required))
                }
            })
        }
    }

    private fun props(vararg entries: Pair<String, JSONObject>): JSONObject =
        JSONObject().apply {
            entries.forEach { (k, v) -> put(k, v) }
        }

    private fun numProp(desc: String) = JSONObject().apply {
        put("type", "NUMBER")
        put("description", desc)
    }

    private fun strProp(desc: String) = JSONObject().apply {
        put("type", "STRING")
        put("description", desc)
    }

    private fun boolProp(desc: String) = JSONObject().apply {
        put("type", "BOOLEAN")
        put("description", desc)
    }

    private fun enumProp(desc: String, values: List<String>) = JSONObject().apply {
        put("type", "STRING")
        put("description", desc)
        put("enum", JSONArray(values))
    }
}
