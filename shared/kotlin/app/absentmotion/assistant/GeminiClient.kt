package app.absentmotion.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class AssistantError { Network, InvalidKey, Quota, BadResponse, Refused, ModelUnavailable, Server, InvalidRequest }

class AssistantFailed(val error: AssistantError, val detail: String = "") : Exception(error.name)

object GeminiClient {
    const val MODEL = "gemini-3.5-flash-lite"

    fun propose(apiKey: String, request: String, summary: JSONObject, extra: String? = null): String {
        return try {
            once(apiKey, request, summary, extra)
        } catch (e: AssistantFailed) {
            if (e.error != AssistantError.Server) throw e
            Thread.sleep(1500)
            once(apiKey, request, summary, extra)
        }
    }

    fun <T> proposeValidated(
        apiKey: String, request: String, summary: JSONObject, extra: String? = null,
        validate: (String) -> T,
    ): Pair<String, T> {
        val raw = propose(apiKey, request, summary, extra)
        return try {
            raw to validate(raw)
        } catch (e: AssistantRefused) {
            val feedback = listOfNotNull(extra, refusalFeedback(raw, e)).joinToString("\n")
            val retryRaw = propose(apiKey, request, summary, feedback)
            retryRaw to validate(retryRaw)
        }
    }

    internal fun refusalFeedback(raw: String, refused: AssistantRefused): String = """
        A proposta anterior foi recusada pela validação local: ${refused.refusal} (${refused.detail}).
        Proposta recusada: ${raw.take(4000)}
        Gere uma proposta nova e completa, corrigindo só o problema. Lembre: add_effect aceita só type,
        name ou layerId, motionId de effectIds, opacity (força 0 a 1) e color; efeito não tem startMs
        nem durationMs; em camada criada nesta proposta o name do add_effect é o nome da camada criada.
        Não invente ação, camada, preset, efeito nem campo.
    """.trimIndent()

    private fun once(apiKey: String, request: String, summary: JSONObject, extra: String?): String {
        val parts = JSONArray()
            .put(JSONObject().put("text", "Pedido do usuário: $request"))
            .put(JSONObject().put("text", "Resumo da cena: $summary"))
        if (!extra.isNullOrBlank()) parts.put(JSONObject().put("text", extra))
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt()))))
            .put("contents", JSONArray().put(JSONObject()
                .put("role", "user")
                .put("parts", parts)))
            .put("generationConfig", JSONObject()
                .put("maxOutputTokens", 4096)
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
                val errorBody = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                throw httpError(code, errorBody)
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

    internal fun httpError(code: Int, body: String): AssistantFailed {
        val error = try { JSONObject(body).optJSONObject("error") } catch (e: Exception) { null }
        val status = error?.optString("status").orEmpty()
        val message = error?.optString("message").orEmpty()
        val safeMessage = message
            .replace(Regex("AIza[0-9A-Za-z_-]+"), "[redacted]")
            .replace(Regex("(?i)(api[_-]?key|key)\\s*[:=]\\s*\\S+"), "$1=[redacted]")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(300)
        val detail = listOf(code.toString(), status, safeMessage).filter { it.isNotBlank() }.joinToString(" ")
        val kind = when {
            code == 429 || status == "RESOURCE_EXHAUSTED" -> AssistantError.Quota
            code == 404 || status == "NOT_FOUND" -> AssistantError.ModelUnavailable
            code in listOf(500, 502, 503, 504) || status in listOf("INTERNAL", "UNAVAILABLE", "DEADLINE_EXCEEDED") -> AssistantError.Server
            code == 401 || code == 403 || status in listOf("UNAUTHENTICATED", "PERMISSION_DENIED") -> AssistantError.InvalidKey
            code == 400 && (message.contains("API key", ignoreCase = true) || message.contains("API_KEY")) -> AssistantError.InvalidKey
            code == 400 || status == "INVALID_ARGUMENT" -> AssistantError.InvalidRequest
            else -> AssistantError.BadResponse
        }
        return AssistantFailed(kind, detail)
    }

    internal fun extract(response: String): String {
        val root = try {
            JSONObject(response)
        } catch (e: Exception) {
            throw AssistantFailed(AssistantError.BadResponse)
        }
        if (root.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty().isNotBlank()) {
            throw AssistantFailed(AssistantError.Refused)
        }
        val candidate = root.optJSONArray("candidates")?.optJSONObject(0)
            ?: throw AssistantFailed(AssistantError.Refused)
        when (candidate.optString("finishReason")) {
            "SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII" -> throw AssistantFailed(AssistantError.Refused)
            "MAX_TOKENS" -> throw AssistantFailed(AssistantError.BadResponse, "MAX_TOKENS")
        }
        val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
            ?: throw AssistantFailed(AssistantError.BadResponse)
        val text = (0 until parts.length()).joinToString("") { index ->
            val part = parts.optJSONObject(index)
            if (part == null || part.optBoolean("thought")) "" else part.optString("text")
        }
        if (text.isBlank()) throw AssistantFailed(AssistantError.BadResponse)
        return text
    }

    internal fun systemPrompt(): String = """
        Você é o assistente criador de motion do Frey Motion. Responda só com JSON no schema, sem texto fora dele.
        Você cria e edita cenas com texto e formas simples, do seu conhecimento, sem ver imagem nenhuma.
        Ações permitidas, no máximo ${AssistantActions.MAX_ACTIONS} no total e ${AssistantActions.MAX_CREATED} camadas criadas:
        create_text {name, text, color #RRGGBB, size, x, y, rotation, opacity, startMs, durationMs,
          motionIn, motionInMs, motionOut, motionOutMs, motionLoop, motionLoopMs};
        create_shape {name, shape de shapes, width, height, color, x, y, rotation, opacity,
          startMs, durationMs, motionIn, motionInMs, motionOut, motionOutMs, motionLoop, motionLoopMs};
        set_text {layerId, text}; set_color {layerId, color}; set_text_size {layerId, size};
        set_size {layerId, width, height}; set_position {layerId, x, y}; set_rotation {layerId, rotation};
        set_opacity {layerId, opacity}; set_timing {layerId, startMs, durationMs};
        set_motion {layerId, slot in/out/loop, motionId de motionPresets ou loopPresets, ou null para remover, ms};
        add_effect {layerId ou name da camada criada, motionId de effectIds, opacity = força 0 a 1, color se o efeito usa cor};
        remove_effect {layerId, motionId}; set_blend {layerId, name de blendModes}.
        Editar só camada de texto ou forma que esteja em layers, usando o id dela. Não apague camada.
        Não invente ação, camada, forma, preset, efeito nem campo. Se o pedido não couber, faça a cena mais próxima que caiba.
        Posição usa canvas.width, canvas.height e canvas.coordinates: origem no canto superior
        esquerdo, x para a direita, y para baixo, pixels do canvas; x,y é o centro da camada.
        Tempos em milissegundos. Propriedade em animatedProperties está animada: mudar cria keyframe no playheadMs.
    """.trimIndent() + "\n" + AssistantManual.manual()

    internal fun schema(): JSONObject {
        fun stringEnum(values: List<String>) = JSONObject().put("type", "STRING").put("enum", JSONArray(values))
        fun str() = JSONObject().put("type", "STRING")
        fun num() = JSONObject().put("type", "NUMBER")
        fun int() = JSONObject().put("type", "INTEGER")
        val fields = listOf(
            "type", "layerId", "name", "text", "shape", "color", "size", "width", "height",
            "x", "y", "rotation", "opacity", "startMs", "durationMs", "slot", "motionId", "ms",
            "motionIn", "motionInMs", "motionOut", "motionOutMs", "motionLoop", "motionLoopMs",
        )
        val item = JSONObject()
            .put("type", "OBJECT")
            .put("properties", JSONObject()
                .put("type", stringEnum(AssistantActions.types))
                .put("layerId", int())
                .put("name", str())
                .put("text", str())
                .put("shape", stringEnum(AssistantActions.shapes))
                .put("color", str())
                .put("size", num())
                .put("width", num())
                .put("height", num())
                .put("x", num())
                .put("y", num())
                .put("rotation", num())
                .put("opacity", num())
                .put("startMs", int())
                .put("durationMs", int())
                .put("slot", stringEnum(listOf("in", "out", "loop")))
                .put("motionId", JSONObject().put("type", "STRING").put("nullable", true))
                .put("ms", int())
                .put("motionIn", str())
                .put("motionInMs", int())
                .put("motionOut", str())
                .put("motionOutMs", int())
                .put("motionLoop", str())
                .put("motionLoopMs", int()))
            .put("required", JSONArray(listOf("type")))
            .put("propertyOrdering", JSONArray(fields))
        return JSONObject()
            .put("type", "OBJECT")
            .put("properties", JSONObject().put(
                "actions",
                JSONObject().put("type", "ARRAY").put("items", item),
            ))
            .put("required", JSONArray(listOf("actions")))
    }
}
