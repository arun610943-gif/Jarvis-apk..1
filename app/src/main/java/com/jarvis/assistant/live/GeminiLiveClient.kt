package com.jarvis.assistant.live

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.jarvis.assistant.data.JarvisVoice
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

/**
 * Low-level OkHttp WebSocket client for Gemini Live BidiGenerateContent.
 * Handles both text and binary UTF-8 JSON frames and preserves HTTP/close codes on error.
 */
class GeminiLiveClient(
    private val listener: Listener
) {
    interface Listener {
        fun onSetupComplete()
        fun onAudioChunk(base64Pcm24k: String)
        fun onInterrupted()
        fun onTurnComplete()
        fun onToolCall(callId: String, name: String, args: JsonObject)
        fun onGoAway()
        fun onFailure(message: String, isTransient: Boolean)
        fun onClosed()
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    @Volatile private var webSocket: WebSocket? = null
    @Volatile private var closedByUser = false

    fun connect(
        apiKey: String,
        voice: JarvisVoice,
        systemInstruction: String,
        includeTools: Boolean = true
    ) {
        closedByUser = false
        val url = "$ENDPOINT?key=$apiKey"
        val request = Request.Builder().url(url).build()

        webSocket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setupPayload = buildSetupJson(voice, systemInstruction, includeTools)
                webSocket.send(setupPayload.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleJsonMessage(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                // Gemini Live sends UTF-8 JSON inside binary frames
                handleJsonMessage(bytes.utf8())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(code, reason)
                if (closedByUser) return
                if (code != 1000 && code != 1001) {
                    val label = if (reason.isNotBlank()) "ws $code: ${reason.take(36)}" else "ws $code"
                    val isTransient = code == 1006 || code == 1011 || code == 1012 || code == 1013
                    listener.onFailure(label, isTransient)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!closedByUser) {
                    listener.onClosed()
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (closedByUser) return
                val httpCode = response?.code
                val msg = when {
                    httpCode != null -> "http $httpCode"
                    !t.message.isNullOrBlank() -> "socket error"
                    else -> "connection failed"
                }
                val isTransient = httpCode == null || httpCode == 429 || httpCode >= 500
                listener.onFailure(msg, isTransient)
            }
        })
    }

    fun sendAudioChunk(base64Pcm16k: String) {
        val msg = JsonObject().apply {
            add("realtimeInput", JsonObject().apply {
                add("audio", JsonObject().apply {
                    addProperty("mimeType", "audio/pcm;rate=16000")
                    addProperty("data", base64Pcm16k)
                })
            })
        }
        webSocket?.send(msg.toString())
    }

    fun sendUserTextTurn(text: String) {
        val msg = JsonObject().apply {
            add("clientContent", JsonObject().apply {
                add("turns", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("role", "user")
                        add("parts", JsonArray().apply {
                            add(JsonObject().apply {
                                addProperty("text", text)
                            })
                        })
                    })
                })
                addProperty("turnComplete", true)
            })
        }
        webSocket?.send(msg.toString())
    }

    fun sendToolResponse(callId: String, name: String, responseObj: JsonObject) {
        val msg = JsonObject().apply {
            add("toolResponse", JsonObject().apply {
                add("functionResponses", JsonArray().apply {
                    add(JsonObject().apply {
                        addProperty("id", callId)
                        addProperty("name", name)
                        add("response", responseObj)
                    })
                })
            })
        }
        webSocket?.send(msg.toString())
    }

    fun close() {
        closedByUser = true
        try {
            webSocket?.close(1000, "done")
        } catch (_: Exception) {
        }
        webSocket = null
    }

    private fun handleJsonMessage(raw: String) {
        val root = try {
            JsonParser.parseString(raw).asJsonObject
        } catch (_: Exception) {
            return
        }

        if (root.has("setupComplete")) {
            listener.onSetupComplete()
            return
        }
        if (root.has("goAway")) {
            listener.onGoAway()
            return
        }

        if (root.has("toolCall")) {
            val calls = root.getAsJsonObject("toolCall")
                ?.getAsJsonArray("functionCalls") ?: return
            for (el in calls) {
                val obj = el.asJsonObject
                val id = obj.get("id")?.asString.orEmpty()
                val name = obj.get("name")?.asString.orEmpty()
                val args = obj.getAsJsonObject("args") ?: JsonObject()
                if (name.isNotEmpty()) {
                    listener.onToolCall(id, name, args)
                }
            }
            return
        }

        val serverContent = root.getAsJsonObject("serverContent") ?: return
        if (serverContent.get("interrupted")?.asBoolean == true) {
            listener.onInterrupted()
        }

        val parts = serverContent.getAsJsonObject("modelTurn")?.getAsJsonArray("parts")
        if (parts != null) {
            for (el in parts) {
                val inline = el.asJsonObject?.getAsJsonObject("inlineData") ?: continue
                val mime = inline.get("mimeType")?.asString.orEmpty()
                if (mime.startsWith("audio/pcm")) {
                    val data = inline.get("data")?.asString
                    if (!data.isNullOrEmpty()) {
                        listener.onAudioChunk(data)
                    }
                }
            }
        }

        if (serverContent.get("turnComplete")?.asBoolean == true) {
            listener.onTurnComplete()
        }
    }

    private fun buildSetupJson(
        voice: JarvisVoice,
        systemInstruction: String,
        includeTools: Boolean
    ): JsonObject = JsonObject().apply {
        add("setup", JsonObject().apply {
            addProperty("model", MODEL_ID)
            add("generationConfig", JsonObject().apply {
                add("responseModalities", JsonArray().apply { add("AUDIO") })
                add("speechConfig", JsonObject().apply {
                    add("voiceConfig", JsonObject().apply {
                        add("prebuiltVoiceConfig", JsonObject().apply {
                            addProperty("voiceName", voice.voiceName)
                        })
                    })
                })
            })
            add("systemInstruction", JsonObject().apply {
                add("parts", JsonArray().apply {
                    add(JsonObject().apply { addProperty("text", systemInstruction) })
                })
            })
            add("realtimeInputConfig", JsonObject().apply {
                add("automaticActivityDetection", JsonObject().apply {
                    addProperty("disabled", false)
                    addProperty("silenceDurationMs", 600)
                })
            })
            add("inputAudioTranscription", JsonObject())
            if (includeTools) {
                add("tools", JsonArray().apply {
                    add(JsonObject().apply {
                        add("functionDeclarations", ToolSchemas.buildFunctionDeclarations())
                    })
                })
            }
        })
    }

    companion object {
        const val ENDPOINT =
            "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
        const val MODEL_ID = "models/gemini-3.1-flash-live-preview"
    }
}
