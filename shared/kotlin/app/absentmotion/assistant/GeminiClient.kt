package app.absentmotion.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class AssistantError { Network, InvalidKey, Quota, BadResponse, Refused }

class AssistantFailed(val error: AssistantError) : Exception(error.name)

object GeminiClient {
    const val MODEL = "gemini-2.5-flash"

    fun propose(apiKey: String, request: String, summary: JSONObject): String {
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
            .put("contents", JSONArray().put(JSONObject()
                .put("role", "user")
                .put("parts", JSONArray()
                    .put(JSONObject().put("text", "Pedido do usuário: $request"))
                    .put(JSONObject().put("text", "Resumo mínimo da camada selecionada: $summary")))))
            .put("generationConfig", JSONObject()
                .put("temperature", 0.2)
                .put("responseMimeType", "application/json")
                .put("responseSchema", schema()))
        val connection = try {
            URL("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent").openConnection() as HttpURLConnection
        } catch (e: IOException) {
            throw AssistantFailed(AssistantError.Network)
        }
        try {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.connectTimeout = 20_000
            connection.readTimeout = 60_000
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("x-goog-api-key", apiKey)
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            if (code !in 200..299) {
                connection.errorStream?.use { it.readBytes() }
                throw AssistantFailed(when (code) {
                    400, 401, 403 -> AssistantError.InvalidKey
                    429 -> AssistantError.Quota
                    else -> AssistantError.BadResponse
                })
            }
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return extract(text)
        } catch (e: AssistantFailed) {
            throw e
        } catch (e: IOException) {
            throw AssistantFailed(AssistantError.Network)
        } finally {
            connection.disconnect()
        }
    }

    internal fun extract(response: String): String {
        val root = try {
            JSONObject(response)
        } catch (e: Exception) {
            throw AssistantFailed(AssistantError.BadResponse)
        }
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
            ?: throw AssistantFailed(AssistantError.Refused)
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            ?: throw AssistantFailed(AssistantError.BadResponse)
        val text = (0 until parts.length()).joinToString("") { parts.optJSONObject(it)?.optString("text").orEmpty() }
        if (text.isBlank()) throw AssistantFailed(AssistantError.BadResponse)
        return text
    }

    private fun systemPrompt(): String = """
        Você é o assistente de edição do Frey Motion. Responda só com JSON no schema, sem texto fora dele.
        Proponha apenas ações da lista permitida, só na camada de texto selecionada descrita no resumo.
        Ações: set_text {text}; set_color {color em #RRGGBB}; set_text_size {size};
        set_position {x, y}; set_opacity {opacity de 0 a 1}; set_duration {durationMs};
        set_motion {slot in ou out, motionId de motionPresets ou null para remover, ms}.
        Não invente ação, camada, preset nem campo. Se o pedido não couber nas ações, devolva a ação mais próxima que caiba.
        Propriedade listada em animatedProperties está animada: mudar o valor cria keyframe no playheadMs.
        Posição usa canvas.width, canvas.height e canvas.coordinates do resumo: origem no canto
        superior esquerdo, x para a direita, y para baixo, unidade em pixels do canvas.
        Duração e tempos em milissegundos.
    """.trimIndent()

    private fun schema(): JSONObject {
        fun stringEnum(values: List<String>) = JSONObject().put("type", "STRING").put("enum", JSONArray(values))
        val item = JSONObject()
            .put("type", "OBJECT")
            .put("properties", JSONObject()
                .put("type", stringEnum(AssistantActions.types))
                .put("text", JSONObject().put("type", "STRING"))
                .put("color", JSONObject().put("type", "STRING"))
                .put("size", JSONObject().put("type", "NUMBER"))
                .put("x", JSONObject().put("type", "NUMBER"))
                .put("y", JSONObject().put("type", "NUMBER"))
                .put("opacity", JSONObject().put("type", "NUMBER"))
                .put("durationMs", JSONObject().put("type", "INTEGER"))
                .put("slot", stringEnum(listOf("in", "out")))
                .put("motionId", JSONObject().put("type", "STRING").put("nullable", true))
                .put("ms", JSONObject().put("type", "INTEGER")))
            .put("required", JSONArray(listOf("type")))
        return JSONObject()
            .put("type", "OBJECT")
            .put("properties", JSONObject().put("actions", JSONObject().put("type", "ARRAY").put("items", item)))
            .put("required", JSONArray(listOf("actions")))
    }
}
