package com.jarvis.assistant.live

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/** Declarations for all 16 tools exposed to Gemini Live. */
object ToolSchemas {

    fun buildFunctionDeclarations(): JsonArray = JsonArray().apply {
        add(fn("inspect_screen", "Read the current screen as a list of numbered labeled elements."))
        add(
            fn(
                "tap",
                "Tap a visible element by its number and exact label from the latest screen list.",
                props = obj(
                    "number" to prop("INTEGER", "Element number from latest inspect_screen"),
                    "label" to prop("STRING", "Exact label of the element"),
                    "mode" to prop("STRING", "click or long_click"),
                    "user_confirmed" to prop("BOOLEAN", "True only after explicit user confirmation for risky actions")
                ),
                required = listOf("number", "label")
            )
        )
        add(
            fn(
                "type_text",
                "Type text into an input element by number and exact label.",
                props = obj(
                    "number" to prop("INTEGER", "Element number from latest inspect_screen"),
                    "label" to prop("STRING", "Exact label of the input element"),
                    "text" to prop("STRING", "Text to type"),
                    "submit" to prop("BOOLEAN", "Submit or press enter after typing"),
                    "clear_first" to prop("BOOLEAN", "Clear existing text before typing")
                ),
                required = listOf("number", "label", "text")
            )
        )
        add(
            fn(
                "scroll",
                "Scroll the active screen in a direction.",
                props = obj(
                    "direction" to prop("STRING", "up, down, left, or right"),
                    "amount" to prop("STRING", "small, medium, or large")
                ),
                required = listOf("direction")
            )
        )
        add(
            fn(
                "press_key",
                "Press a global navigation key.",
                props = obj("key" to prop("STRING", "back, home, recents, or notifications")),
                required = listOf("key")
            )
        )
        add(
            fn(
                "wait",
                "Wait briefly for a loading screen to settle.",
                props = obj("ms" to prop("INTEGER", "Milliseconds to wait (max 3000)"))
            )
        )
        add(
            fn(
                "open_app",
                "Open an installed app by name or package.",
                props = obj("app_name" to prop("STRING", "Human-readable app name")),
                required = listOf("app_name")
            )
        )
        add(
            fn(
                "open_url",
                "Open an http or https URL directly.",
                props = obj("url" to prop("STRING", "Full http or https URL")),
                required = listOf("url")
            )
        )
        add(
            fn(
                "media_control",
                "Control active media playback.",
                props = obj("action" to prop("STRING", "play, pause, toggle, next, or previous")),
                required = listOf("action")
            )
        )
        add(
            fn(
                "set_volume",
                "Adjust media volume by percent or step direction.",
                props = obj(
                    "percent" to prop("INTEGER", "Target volume 0-100"),
                    "direction" to prop("STRING", "up, down, mute, or unmute")
                )
            )
        )
        add(
            fn(
                "set_flashlight",
                "Turn the device flashlight on or off.",
                props = obj("on" to prop("BOOLEAN", "True for on, false for off")),
                required = listOf("on")
            )
        )
        add(
            fn(
                "set_alarm",
                "Create an alarm for the specified time.",
                props = obj(
                    "hour" to prop("INTEGER", "Hour 0-23"),
                    "minute" to prop("INTEGER", "Minute 0-59"),
                    "label" to prop("STRING", "Optional alarm label")
                ),
                required = listOf("hour", "minute")
            )
        )
        add(
            fn(
                "set_timer",
                "Start a countdown timer.",
                props = obj(
                    "seconds" to prop("INTEGER", "Duration in seconds"),
                    "label" to prop("STRING", "Optional timer label")
                ),
                required = listOf("seconds")
            )
        )
        add(
            fn(
                "call_contact",
                "Call a contact by name or phone number.",
                props = obj(
                    "name" to prop("STRING", "Contact name or phone number"),
                    "user_confirmed" to prop("BOOLEAN", "True only after explicit yes for uncalled numbers")
                ),
                required = listOf("name")
            )
        )
        add(
            fn(
                "set_voice",
                "Switch Jarvis voice mid-conversation.",
                props = obj("name" to prop("STRING", "One of: Aoede, Charon, Kore, Fenrir, Puck, Leda, Orus, Zephyr")),
                required = listOf("name")
            )
        )
        add(
            fn(
                "task_done",
                "Mark the current multi-step task complete with a short summary.",
                props = obj("summary" to prop("STRING", "Short factual result summary")),
                required = listOf("summary")
            )
        )
    }

    private fun fn(
        name: String,
        description: String,
        props: JsonObject = JsonObject(),
        required: List<String> = emptyList()
    ): JsonObject = JsonObject().apply {
        addProperty("name", name)
        addProperty("description", description)
        if (props.size() > 0) {
            add("parameters", JsonObject().apply {
                addProperty("type", "OBJECT")
                add("properties", props)
                if (required.isNotEmpty()) {
                    add("required", JsonArray().apply { required.forEach { add(it) } })
                }
            })
        }
    }

    private fun obj(vararg pairs: Pair<String, JsonObject>): JsonObject = JsonObject().apply {
        pairs.forEach { (k, v) -> add(k, v) }
    }

    private fun prop(type: String, description: String): JsonObject = JsonObject().apply {
        addProperty("type", type)
        addProperty("description", description)
    }
}
