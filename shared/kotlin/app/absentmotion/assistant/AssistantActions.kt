package app.absentmotion.assistant

import app.absentmotion.model.Animations
import app.absentmotion.model.Layer
import app.absentmotion.model.MOTION_MAX_MS
import app.absentmotion.model.MOTION_MIN_MS
import app.absentmotion.model.MotionSlot
import app.absentmotion.model.PropRef
import app.absentmotion.model.Scene
import app.absentmotion.model.content
import app.absentmotion.model.formatColor
import app.absentmotion.model.isKeyframed
import app.absentmotion.model.motion
import app.absentmotion.model.textSize
import app.absentmotion.model.withAnimation
import app.absentmotion.model.withContent
import app.absentmotion.model.withTextSize
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

enum class AssistantField { Text, Color, TextSize, Position, Opacity, Duration, MotionIn, MotionOut }

data class AssistantChange(
    val field: AssistantField,
    val before: String,
    val after: String,
    val keyframeMs: Int? = null,
    val gradientToSolid: Boolean = false,
)

data class AssistantProposal(val scene: Scene, val changes: List<AssistantChange>)

enum class AssistantRefusal { Empty, UnknownAction, Duplicate, BadValue, OutOfRange, UnknownMotion, NotText }

class AssistantRefused(val refusal: AssistantRefusal, val detail: String = "") : Exception(detail)

sealed interface AssistantAction {
    data class SetText(val text: String) : AssistantAction
    data class SetColor(val color: Int) : AssistantAction
    data class SetTextSize(val size: Float) : AssistantAction
    data class SetPosition(val x: Float, val y: Float) : AssistantAction
    data class SetOpacity(val opacity: Float) : AssistantAction
    data class SetDuration(val durationMs: Int) : AssistantAction
    data class SetMotion(val slot: MotionSlot, val motionId: String?, val ms: Int) : AssistantAction
}

object AssistantActions {
    val types = listOf("set_text", "set_color", "set_text_size", "set_position", "set_opacity", "set_duration", "set_motion")

    fun summary(projectDurationMs: Int, fps: Int, groupName: String?, scene: Scene, layer: Layer, playheadMs: Int): JSONObject {
        val sampled = layer.at(playheadMs, scene.fps, drawn = true)
        val animated = listOfNotNull(
            "color".takeIf { layer.element(PropRef.FillColor)?.isKeyframed == true },
            "position".takeIf { layer.element(PropRef.Location)?.isKeyframed == true },
            "opacity".takeIf { layer.element(PropRef.Opacity)?.isKeyframed == true },
        )
        fun motionJson(slot: MotionSlot): JSONObject? = layer.motion(slot)?.takeIf { !it.transition }?.let {
            JSONObject().put("id", it.id).put("ms", it.ms)
        }
        return JSONObject()
            .put("project", JSONObject().put("durationMs", projectDurationMs).put("fps", fps))
            .put("canvas", JSONObject()
                .put("width", scene.width)
                .put("height", scene.height)
                .put("coordinates", JSONObject()
                    .put("origin", "top-left")
                    .put("xAxis", "right")
                    .put("yAxis", "down")
                    .put("unit", "canvas pixels")
                    .put("visibleX", JSONArray(listOf(0, scene.width)))
                    .put("visibleY", JSONArray(listOf(0, scene.height)))
                    .put("center", JSONObject().put("x", scene.width / 2.0).put("y", scene.height / 2.0))))
            .put("group", groupName?.let { JSONObject().put("name", it) } ?: JSONObject.NULL)
            .put("playheadMs", playheadMs)
            .put("layer", JSONObject()
                .put("text", layer.content)
                .put("fillType", layer.fillType)
                .put("color", formatColor(sampled.fillColor))
                .put("textSize", sampled.textSize.toDouble())
                .put("position", JSONObject().put("x", sampled.location[0].toDouble()).put("y", sampled.location[1].toDouble()))
                .put("opacity", sampled.opacity.toDouble())
                .put("startMs", layer.startTime)
                .put("endMs", layer.endTime)
                .put("durationMs", layer.endTime - layer.startTime)
                .put("animatedProperties", JSONArray(animated))
                .put("motionIn", motionJson(MotionSlot.In) ?: JSONObject.NULL)
                .put("motionOut", motionJson(MotionSlot.Out) ?: JSONObject.NULL))
            .put("motionPresets", JSONArray(Animations.InOut.map { it.id }))
    }

    fun parse(raw: String, scene: Scene, layer: Layer, projectDurationMs: Int): List<AssistantAction> {
        if (layer.kind != "text") throw AssistantRefused(AssistantRefusal.NotText)
        val root = try {
            JSONObject(cleanJson(raw))
        } catch (e: Exception) {
            throw AssistantRefused(AssistantRefusal.BadValue, "json")
        }
        if (root.keys().asSequence().any { it != "actions" && !root.isNull(it) }) throw AssistantRefused(AssistantRefusal.BadValue, "root")
        val array = root.optJSONArray("actions") ?: throw AssistantRefused(AssistantRefusal.BadValue, "actions")
        if (array.length() == 0) throw AssistantRefused(AssistantRefusal.Empty)
        if (array.length() > 8) throw AssistantRefused(AssistantRefusal.OutOfRange, "actions")
        val seen = HashSet<String>()
        return (0 until array.length()).map { index ->
            val item = array.optJSONObject(index) ?: throw AssistantRefused(AssistantRefusal.BadValue, "action")
            val type = item.optString("type")
            if (type !in types) throw AssistantRefused(AssistantRefusal.UnknownAction, type)
            val slot = if (type == "set_motion") item.optString("slot") else ""
            if (!seen.add(type + slot)) throw AssistantRefused(AssistantRefusal.Duplicate, type)
            when (type) {
                "set_text" -> {
                    keys(item, setOf("type", "text"))
                    val text = item.optString("text")
                    if (text.isBlank() || text.length > 500) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                    AssistantAction.SetText(text)
                }
                "set_color" -> {
                    keys(item, setOf("type", "color"))
                    AssistantAction.SetColor(color(item.optString("color")) ?: throw AssistantRefused(AssistantRefusal.BadValue, type))
                }
                "set_text_size" -> {
                    keys(item, setOf("type", "size"))
                    val size = number(item, "size")
                    if (size !in 1.0..1000.0) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                    AssistantAction.SetTextSize(size.toFloat())
                }
                "set_position" -> {
                    keys(item, setOf("type", "x", "y"))
                    val x = number(item, "x")
                    val y = number(item, "y")
                    if (x !in -scene.width.toDouble()..2.0 * scene.width || y !in -scene.height.toDouble()..2.0 * scene.height) {
                        throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                    }
                    AssistantAction.SetPosition(x.toFloat(), y.toFloat())
                }
                "set_opacity" -> {
                    keys(item, setOf("type", "opacity"))
                    val opacity = number(item, "opacity")
                    if (opacity !in 0.0..1.0) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                    AssistantAction.SetOpacity(opacity.toFloat())
                }
                "set_duration" -> {
                    keys(item, setOf("type", "durationMs"))
                    val duration = integer(item, "durationMs")
                    val cap = maxOf(projectDurationMs, layer.endTime - layer.startTime)
                    if (duration !in 100..cap) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                    AssistantAction.SetDuration(duration)
                }
                else -> {
                    keys(item, setOf("type", "slot", "motionId", "ms"))
                    val motionSlot = when (slot) {
                        "in" -> MotionSlot.In
                        "out" -> MotionSlot.Out
                        else -> throw AssistantRefused(AssistantRefusal.BadValue, type)
                    }
                    val motionId = if (item.isNull("motionId")) null else item.optString("motionId").ifBlank { null }
                    if (motionId != null && Animations.find(motionId) == null) throw AssistantRefused(AssistantRefusal.UnknownMotion, motionId)
                    val ms = if (item.has("ms") && !item.isNull("ms")) integer(item, "ms") else 500
                    if (ms !in MOTION_MIN_MS..MOTION_MAX_MS) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                    AssistantAction.SetMotion(motionSlot, motionId, ms)
                }
            }
        }
    }

    fun propose(scene: Scene, layer: Layer, playheadMs: Int, actions: List<AssistantAction>): AssistantProposal {
        if (layer.kind != "text") throw AssistantRefused(AssistantRefusal.NotText)
        val sampled = layer.at(playheadMs, scene.fps, drawn = true)
        val changes = ArrayList<AssistantChange>()
        fun keyMs(ref: PropRef): Int? = playheadMs.takeIf { layer.element(ref)?.isKeyframed == true }
        var next = scene.update(layer.id, playheadMs, drawn = true) { current ->
            var edited = current
            for (action in actions) {
                edited = when (action) {
                    is AssistantAction.SetText -> edited.withContent(action.text).also {
                        changes += AssistantChange(AssistantField.Text, layer.content, action.text)
                    }
                    is AssistantAction.SetColor -> edited.withFill("color", action.color).also {
                        changes += AssistantChange(
                            AssistantField.Color,
                            formatColor(sampled.fillColor),
                            formatColor(action.color),
                            keyMs(PropRef.FillColor),
                            gradientToSolid = layer.fillType == "gradient",
                        )
                    }
                    is AssistantAction.SetTextSize -> edited.withTextSize(action.size).also {
                        changes += AssistantChange(AssistantField.TextSize, number(sampled.textSize), number(action.size))
                    }
                    is AssistantAction.SetPosition -> edited.withTransform("location", action.x, action.y, sampled.location[2]).also {
                        changes += AssistantChange(
                            AssistantField.Position,
                            "${number(sampled.location[0])}, ${number(sampled.location[1])}",
                            "${number(action.x)}, ${number(action.y)}",
                            keyMs(PropRef.Location),
                        )
                    }
                    is AssistantAction.SetOpacity -> edited.withTransform("opacity", action.opacity).also {
                        changes += AssistantChange(AssistantField.Opacity, number(sampled.opacity), number(action.opacity), keyMs(PropRef.Opacity))
                    }
                    is AssistantAction.SetDuration -> edited.withTimes(layer.startTime, layer.startTime + action.durationMs).also {
                        changes += AssistantChange(AssistantField.Duration, "${layer.endTime - layer.startTime} ms", "${action.durationMs} ms")
                    }
                    is AssistantAction.SetMotion -> edited
                }
            }
            edited
        }
        for (action in actions.filterIsInstance<AssistantAction.SetMotion>()) {
            val before = layer.motion(action.slot)?.takeIf { !it.transition }?.let { "${it.id} ${it.ms} ms" } ?: "-"
            val after = action.motionId?.let { "$it ${action.ms} ms" } ?: "-"
            changes += AssistantChange(if (action.slot == MotionSlot.In) AssistantField.MotionIn else AssistantField.MotionOut, before, after)
            next = next.withAnimation(layer.id, action.slot, action.motionId, action.ms)
        }
        return AssistantProposal(next, changes)
    }

    private fun keys(item: JSONObject, allowed: Set<String>) {
        if (item.keys().asSequence().any { it !in allowed && !item.isNull(it) }) throw AssistantRefused(AssistantRefusal.BadValue, item.optString("type"))
    }

    internal fun cleanJson(raw: String): String {
        var text = raw.trim()
        if (text.startsWith("```")) {
            text = text.removePrefix("```json").removePrefix("```JSON").removePrefix("```").trim()
            if (text.endsWith("```")) text = text.dropLast(3).trim()
        }
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        return if (start >= 0 && end > start) text.substring(start, end + 1) else text
    }

    private fun number(item: JSONObject, name: String): Double {
        if (!item.has(name) || item.isNull(name)) throw AssistantRefused(AssistantRefusal.BadValue, name)
        val value = item.optDouble(name, Double.NaN).takeIf { it.isFinite() }
            ?: item.optString(name).toDoubleOrNull() ?: Double.NaN
        if (!value.isFinite()) throw AssistantRefused(AssistantRefusal.BadValue, name)
        return value
    }

    private fun integer(item: JSONObject, name: String): Int {
        val value = number(item, name)
        if (value != value.roundToInt().toDouble()) throw AssistantRefused(AssistantRefusal.BadValue, name)
        return value.roundToInt()
    }

    private fun color(text: String): Int? {
        val hex = text.trim().removePrefix("#")
        return when (hex.length) {
            6 -> hex.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
            8 -> hex.toLongOrNull(16)?.toInt()
            else -> null
        }
    }

    private fun number(value: Float): String =
        if (value == value.roundToInt().toFloat()) value.roundToInt().toString()
        else String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
}
