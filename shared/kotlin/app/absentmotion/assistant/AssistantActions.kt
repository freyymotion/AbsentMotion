package app.absentmotion.assistant

import app.absentmotion.model.Animations
import app.absentmotion.model.LOOP_MAX_MS
import app.absentmotion.model.LOOP_MIN_MS
import app.absentmotion.model.Layer
import app.absentmotion.model.MOTION_MAX_MS
import app.absentmotion.model.MOTION_MIN_MS
import app.absentmotion.model.MotionSlot
import app.absentmotion.model.PropRef
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.addEffect
import app.absentmotion.model.blend
import app.absentmotion.model.effects
import app.absentmotion.model.removeEffect
import app.absentmotion.model.withBlend
import app.absentmotion.model.content
import app.absentmotion.model.formatColor
import app.absentmotion.model.formatFloats
import app.absentmotion.model.isKeyframed
import app.absentmotion.model.motion
import app.absentmotion.model.textSize
import app.absentmotion.model.withAnimation
import app.absentmotion.model.withContent
import app.absentmotion.model.withTextSize
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

enum class AssistantField { Created, Text, Color, TextSize, Size, Position, Rotation, Opacity, Timing, MotionIn, MotionOut, MotionLoop, Effect, Blend }

data class AssistantChange(
    val layerName: String,
    val field: AssistantField,
    val before: String,
    val after: String,
    val keyframeMs: Int? = null,
    val gradientToSolid: Boolean = false,
)

data class AssistantProposal(val scene: Scene, val changes: List<AssistantChange>)

enum class AssistantRefusal { Empty, UnknownAction, Duplicate, BadValue, OutOfRange, UnknownMotion, UnknownEffect, NotText, UnknownLayer, WrongKind, TooMany }

class AssistantRefused(val refusal: AssistantRefusal, val detail: String = "") : Exception(detail)

data class AssistantMotion(val slot: MotionSlot, val motionId: String?, val ms: Int)

sealed interface AssistantAction {
    data class CreateText(
        val name: String, val text: String, val color: Int, val size: Float,
        val x: Float, val y: Float, val rotation: Float, val opacity: Float,
        val startMs: Int, val durationMs: Int, val motions: List<AssistantMotion>,
    ) : AssistantAction

    data class CreateShape(
        val name: String, val shape: String, val width: Float, val height: Float, val color: Int,
        val x: Float, val y: Float, val rotation: Float, val opacity: Float,
        val startMs: Int, val durationMs: Int, val motions: List<AssistantMotion>,
    ) : AssistantAction

    data class SetText(val layerId: Long, val text: String) : AssistantAction
    data class SetColor(val layerId: Long, val color: Int) : AssistantAction
    data class SetTextSize(val layerId: Long, val size: Float) : AssistantAction
    data class SetSize(val layerId: Long, val width: Float, val height: Float) : AssistantAction
    data class SetPosition(val layerId: Long, val x: Float, val y: Float) : AssistantAction
    data class SetRotation(val layerId: Long, val degrees: Float) : AssistantAction
    data class SetOpacity(val layerId: Long, val opacity: Float) : AssistantAction
    data class SetTiming(val layerId: Long, val startMs: Int?, val durationMs: Int?) : AssistantAction
    data class SetMotion(val layerId: Long, val motion: AssistantMotion) : AssistantAction
    data class AddEffect(val layerId: Long?, val targetName: String?, val effect: AssistantEffect, val amount: Float, val color: Int?) : AssistantAction
    data class RemoveEffect(val layerId: Long, val effectId: String) : AssistantAction
    data class SetBlend(val layerId: Long, val blend: String) : AssistantAction
}

object AssistantActions {
    val types = listOf(
        "create_text", "create_shape", "set_text", "set_color", "set_text_size", "set_size",
        "set_position", "set_rotation", "set_opacity", "set_timing", "set_motion", "add_effect", "remove_effect", "set_blend",
    )
    val shapes = listOf("rectangle", "rounded-rectangle", "circle", "triangle", "star", "polygon", "plus", "line")
    const val MAX_ACTIONS = 24
    const val MAX_CREATED = 12

    fun summary(
        projectDurationMs: Int, fps: Int, groupName: String?, scene: Scene,
        selectedId: Long?, playheadMs: Int,
    ): JSONObject {
        fun motionJson(layer: Layer, slot: MotionSlot): JSONObject? =
            layer.motion(slot)?.takeIf { !it.transition }?.let { JSONObject().put("id", it.id).put("ms", it.ms) }
        fun layerJson(layer: Layer): JSONObject {
            val sampled = layer.at(playheadMs, scene.fps, drawn = true)
            val animated = listOfNotNull(
                "color".takeIf { layer.element(PropRef.FillColor)?.isKeyframed == true },
                "position".takeIf { layer.element(PropRef.Location)?.isKeyframed == true },
                "rotation".takeIf { layer.element(PropRef.Rotation)?.isKeyframed == true },
                "opacity".takeIf { layer.element(PropRef.Opacity)?.isKeyframed == true },
            )
            val json = JSONObject()
                .put("id", layer.id)
                .put("name", layer.label.take(80))
                .put("kind", layer.kind)
                .put("selected", layer.id == selectedId)
                .put("startMs", layer.startTime)
                .put("endMs", layer.endTime)
                .put("fillType", layer.fillType)
                .put("color", formatColor(sampled.fillColor))
                .put("position", JSONObject().put("x", sampled.location[0].toDouble()).put("y", sampled.location[1].toDouble()))
                .put("rotation", sampled.rotation.toDouble())
                .put("opacity", sampled.opacity.toDouble())
                .put("animatedProperties", JSONArray(animated))
                .put("motionIn", motionJson(layer, MotionSlot.In) ?: JSONObject.NULL)
                .put("motionOut", motionJson(layer, MotionSlot.Out) ?: JSONObject.NULL)
                .put("motionLoop", motionJson(layer, MotionSlot.Loop) ?: JSONObject.NULL)
                .put("blend", layer.blend)
                .put("effects", JSONArray(layer.effects.filter { it["gen"] == null }.mapNotNull { it["id"]?.removePrefix("absent.") }))
            if (layer.kind == "text") {
                json.put("text", layer.content.take(500)).put("textSize", sampled.textSize.toDouble())
            }
            if (layer.kind == "shape") {
                json.put("shape", layer.shape)
                layer.prop("size")?.takeIf { it.size >= 2 }?.let {
                    json.put("width", it[0].toDouble()).put("height", it[1].toDouble())
                }
            }
            return json
        }
        val layers = scene.layers.filter { it.kind == "text" || it.kind == "shape" }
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
            .put("selectedLayerId", selectedId ?: JSONObject.NULL)
            .put("layers", JSONArray(layers.take(60).map(::layerJson)))
            .put("layersTruncated", layers.size > 60)
            .put("shapes", JSONArray(shapes))
            .put("motionPresets", JSONArray(Animations.InOut.map { it.id }))
            .put("loopPresets", JSONArray(Animations.Loops.map { it.first }))
            .put("effectIds", JSONArray(AssistantManual.effects.map { it.id }))
            .put("blendModes", JSONArray(AssistantManual.blends))
    }

    fun parse(raw: String, scene: Scene, projectDurationMs: Int, playheadMs: Int): List<AssistantAction> {
        val root = try {
            JSONObject(cleanJson(raw))
        } catch (e: Exception) {
            throw AssistantRefused(AssistantRefusal.BadValue, "json")
        }
        if (root.keys().asSequence().any { it != "actions" && !root.isNull(it) }) throw AssistantRefused(AssistantRefusal.BadValue, "root")
        val array = root.optJSONArray("actions") ?: throw AssistantRefused(AssistantRefusal.BadValue, "actions")
        if (array.length() == 0) throw AssistantRefused(AssistantRefusal.Empty)
        if (array.length() > MAX_ACTIONS) throw AssistantRefused(AssistantRefusal.TooMany, "actions")
        val seen = HashSet<String>()
        var created = 0
        return (0 until array.length()).map { index ->
            val item = array.optJSONObject(index) ?: throw AssistantRefused(AssistantRefusal.BadValue, "action")
            val type = item.optString("type")
            if (type !in types) throw AssistantRefused(AssistantRefusal.UnknownAction, type)
            when (type) {
                "create_text", "create_shape" -> {
                    created++
                    if (created > MAX_CREATED) throw AssistantRefused(AssistantRefusal.TooMany, "created")
                    createAction(type, item, scene, playheadMs)
                }
                "add_effect" -> {
                    val action = addEffectAction(item, scene)
                    val target = action.layerId?.toString() ?: action.targetName?.let { "name:${normalize(it)}" } ?: "implicit:$index"
                    if (!seen.add("$type:$target:${action.effect.id}")) throw AssistantRefused(AssistantRefusal.Duplicate, type)
                    action
                }
                else -> {
                    val layerId = layerId(item)
                    val slot = if (type == "set_motion") item.optString("slot") else ""
                    if (!seen.add("$type:$layerId:$slot")) throw AssistantRefused(AssistantRefusal.Duplicate, type)
                    editAction(type, item, scene, layerId)
                }
            }
        }
    }

    private fun createAction(
        type: String, item: JSONObject, scene: Scene, playheadMs: Int,
    ): AssistantAction {
        val common = setOf(
            "type", "name", "color", "x", "y", "rotation", "opacity", "startMs", "durationMs",
            "motionIn", "motionInMs", "motionOut", "motionOutMs", "motionLoop", "motionLoopMs",
        )
        val name = optText(item, "name", 60)
        val color = optColor(item) ?: 0xFFFFFFFF.toInt()
        val x = optNumber(item, "x", scene.width / 2.0)
        val y = optNumber(item, "y", scene.height / 2.0)
        positionRange(scene, x, y, type)
        val rotation = optNumber(item, "rotation", 0.0)
        if (rotation !in -360.0..360.0) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
        val opacity = optNumber(item, "opacity", 1.0)
        if (opacity !in 0.0..1.0) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
        val startMs = optInteger(item, "startMs", playheadMs)
        val durationMs = optInteger(item, "durationMs", 3000)
        timingRange(startMs, durationMs, type)
        val motions = createMotions(item)
        return if (type == "create_text") {
            keys(item, common + setOf("text", "size"))
            val text = item.optString("text")
            if (text.isBlank() || text.length > 500) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
            val size = optNumber(item, "size", 64.0)
            if (size !in 1.0..1000.0) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
            AssistantAction.CreateText(
                name.ifBlank { text.take(40) }, text, color, size.toFloat(), x.toFloat(), y.toFloat(),
                rotation.toFloat(), opacity.toFloat(), startMs, durationMs, motions,
            )
        } else {
            keys(item, common + setOf("shape", "width", "height"))
            val shape = item.optString("shape")
            if (shape !in shapes) throw AssistantRefused(AssistantRefusal.BadValue, "shape")
            val width = optNumber(item, "width", 200.0)
            val height = optNumber(item, "height", 200.0)
            if (width !in 1.0..4.0 * scene.width || height !in 1.0..4.0 * scene.height) {
                throw AssistantRefused(AssistantRefusal.OutOfRange, type)
            }
            AssistantAction.CreateShape(
                name.ifBlank { shape }, shape, width.toFloat(), height.toFloat(), color,
                x.toFloat(), y.toFloat(), rotation.toFloat(), opacity.toFloat(), startMs, durationMs, motions,
            )
        }
    }

    private fun editAction(
        type: String, item: JSONObject, scene: Scene, layerId: Long,
    ): AssistantAction {
        val layer = scene.layer(layerId) ?: throw AssistantRefused(AssistantRefusal.UnknownLayer, layerId.toString())
        if (layer.kind != "text" && layer.kind != "shape") throw AssistantRefused(AssistantRefusal.WrongKind, layer.kind)
        return when (type) {
            "set_text" -> {
                keys(item, setOf("type", "layerId", "text"))
                if (layer.kind != "text") throw AssistantRefused(AssistantRefusal.WrongKind, type)
                val text = item.optString("text")
                if (text.isBlank() || text.length > 500) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                AssistantAction.SetText(layerId, text)
            }
            "set_color" -> {
                keys(item, setOf("type", "layerId", "color"))
                AssistantAction.SetColor(layerId, color(item.optString("color")) ?: throw AssistantRefused(AssistantRefusal.BadValue, type))
            }
            "set_text_size" -> {
                keys(item, setOf("type", "layerId", "size"))
                if (layer.kind != "text") throw AssistantRefused(AssistantRefusal.WrongKind, type)
                val size = number(item, "size")
                if (size !in 1.0..1000.0) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                AssistantAction.SetTextSize(layerId, size.toFloat())
            }
            "set_size" -> {
                keys(item, setOf("type", "layerId", "width", "height"))
                if (layer.kind != "shape") throw AssistantRefused(AssistantRefusal.WrongKind, type)
                val width = number(item, "width")
                val height = number(item, "height")
                if (width !in 1.0..4.0 * scene.width || height !in 1.0..4.0 * scene.height) {
                    throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                }
                AssistantAction.SetSize(layerId, width.toFloat(), height.toFloat())
            }
            "set_position" -> {
                keys(item, setOf("type", "layerId", "x", "y"))
                val x = number(item, "x")
                val y = number(item, "y")
                positionRange(scene, x, y, type)
                AssistantAction.SetPosition(layerId, x.toFloat(), y.toFloat())
            }
            "set_rotation" -> {
                keys(item, setOf("type", "layerId", "rotation"))
                val rotation = number(item, "rotation")
                if (rotation !in -360.0..360.0) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                AssistantAction.SetRotation(layerId, rotation.toFloat())
            }
            "set_opacity" -> {
                keys(item, setOf("type", "layerId", "opacity"))
                val opacity = number(item, "opacity")
                if (opacity !in 0.0..1.0) throw AssistantRefused(AssistantRefusal.OutOfRange, type)
                AssistantAction.SetOpacity(layerId, opacity.toFloat())
            }
            "set_timing" -> {
                keys(item, setOf("type", "layerId", "startMs", "durationMs"))
                val startMs = if (item.has("startMs") && !item.isNull("startMs")) integer(item, "startMs") else null
                val durationMs = if (item.has("durationMs") && !item.isNull("durationMs")) integer(item, "durationMs") else null
                if (startMs == null && durationMs == null) throw AssistantRefused(AssistantRefusal.BadValue, type)
                timingRange(startMs ?: layer.startTime, durationMs ?: (layer.endTime - layer.startTime), type)
                AssistantAction.SetTiming(layerId, startMs, durationMs)
            }
            "set_motion" -> {
                keys(item, setOf("type", "layerId", "slot", "motionId", "ms"))
                AssistantAction.SetMotion(layerId, motion(item.optString("slot"), item, "motionId", "ms"))
            }
            "remove_effect" -> {
                keys(item, setOf("type", "layerId", "motionId"))
                val effect = AssistantManual.effect(item.optString("motionId"))
                    ?: throw AssistantRefused(AssistantRefusal.UnknownEffect, item.optString("motionId"))
                if (layer.effects.none { it["gen"] == null && it["id"] == "absent.${effect.id}" }) {
                    throw AssistantRefused(AssistantRefusal.BadValue, effect.id)
                }
                AssistantAction.RemoveEffect(layerId, effect.id)
            }
            else -> {
                keys(item, setOf("type", "layerId", "name"))
                val blend = item.optString("name")
                if (blend !in AssistantManual.blends) throw AssistantRefused(AssistantRefusal.BadValue, "blend")
                AssistantAction.SetBlend(layerId, blend)
            }
        }
    }

    private fun addEffectAction(item: JSONObject, scene: Scene): AssistantAction.AddEffect {
        keys(item, setOf("type", "layerId", "name", "motionId", "opacity", "color"))
        val effectId = item.optString("motionId")
        val effect = AssistantManual.effect(effectId) ?: throw AssistantRefused(AssistantRefusal.UnknownEffect, effectId)
        val rawAmount = optNumber(item, "opacity", 0.5)
        val amount = (if (rawAmount > 1.0 && rawAmount <= 100.0) rawAmount / 100.0 else rawAmount).coerceIn(0.0, 1.0)
        val color = optColor(item)
        if (item.has("layerId") && !item.isNull("layerId")) {
            val layerId = layerId(item)
            val layer = scene.layer(layerId) ?: throw AssistantRefused(AssistantRefusal.UnknownLayer, layerId.toString())
            if (layer.kind != "text" && layer.kind != "shape") throw AssistantRefused(AssistantRefusal.WrongKind, layer.kind)
            return AssistantAction.AddEffect(layerId, null, effect, amount.toFloat(), color)
        }
        val name = optText(item, "name", 60)
        return AssistantAction.AddEffect(null, name.ifBlank { null }, effect, amount.toFloat(), color)
    }

    fun propose(scene: Scene, playheadMs: Int, actions: List<AssistantAction>): AssistantProposal {
        var next = scene
        val changes = ArrayList<AssistantChange>()
        val motions = ArrayList<Pair<Long, AssistantMotion>>()
        val createdIds = HashMap<String, Long>()
        val createdOrder = ArrayList<Long>()
        val effectActions = ArrayList<AssistantAction>()
        val newId = scene.freeLayerIds()
        for (action in actions) {
            when (action) {
                is AssistantAction.CreateText -> {
                    val id = newId()
                    createdIds[normalize(action.name)] = id
                    createdIds.putIfAbsent(normalize(action.text), id)
                    createdOrder += id
                    val layer = textLayer(id, action)
                    next = next.add(layer)
                    changes += AssistantChange(action.name, AssistantField.Created, "-", "\"${action.text}\" ${action.startMs}–${action.startMs + action.durationMs} ms")
                    action.motions.forEach { motions += id to it }
                }
                is AssistantAction.CreateShape -> {
                    val id = newId()
                    createdIds[normalize(action.name)] = id
                    createdOrder += id
                    val layer = shapeLayer(id, action)
                    next = next.add(layer)
                    changes += AssistantChange(
                        action.name, AssistantField.Created, "-",
                        "${action.shape} ${number(action.width)}x${number(action.height)} ${action.startMs}–${action.startMs + action.durationMs} ms",
                    )
                    action.motions.forEach { motions += id to it }
                }
                is AssistantAction.SetMotion -> motions += action.layerId to action.motion
                is AssistantAction.AddEffect, is AssistantAction.RemoveEffect, is AssistantAction.SetBlend -> effectActions += action
                else -> next = applyEdit(next, scene, playheadMs, action, changes)
            }
        }
        for (action in effectActions) {
            next = applyEffect(next, createdIds, createdOrder, action, changes)
        }
        for ((layerId, motion) in motions) {
            val beforeLayer = next.layer(layerId) ?: continue
            val before = beforeLayer.motion(motion.slot)?.takeIf { !it.transition }?.let { "${it.id} ${it.ms} ms" } ?: "-"
            val after = motion.motionId?.let { "$it ${motion.ms} ms" } ?: "-"
            val field = when (motion.slot) {
                MotionSlot.In -> AssistantField.MotionIn
                MotionSlot.Out -> AssistantField.MotionOut
                MotionSlot.Loop -> AssistantField.MotionLoop
            }
            changes += AssistantChange(beforeLayer.label, field, before, after)
            next = next.withAnimation(layerId, motion.slot, motion.motionId, motion.ms)
        }
        return AssistantProposal(next, changes)
    }

    private fun applyEffect(
        next: Scene, createdIds: Map<String, Long>, createdOrder: List<Long>,
        action: AssistantAction, changes: MutableList<AssistantChange>,
    ): Scene = when (action) {
        is AssistantAction.AddEffect -> {
            val layerId = action.layerId
                ?: action.targetName?.let { createdIds[normalize(it)] }
                ?: if (action.targetName == null) createdOrder.lastOrNull() else null
            val layer = layerId?.let { next.layer(it) }
            if (layerId == null || layer == null) {
                throw AssistantRefused(AssistantRefusal.UnknownLayer, action.targetName ?: "add_effect:name")
            }
            val props = LinkedHashMap<String, String>()
            props[action.effect.param] = formatFloats(floatArrayOf(action.effect.value(action.amount)))
            if (action.effect.id == "swing") {
                props["angle1"] = formatFloats(floatArrayOf(-action.effect.value(action.amount)))
            }
            props.putAll(action.effect.fixed)
            if (action.effect.colorParam) {
                props["color"] = formatColor(action.color ?: 0xFFFFFFFF.toInt())
            }
            val node = XmlNode(
                "effect", linkedMapOf("id" to "absent.${action.effect.id}", "hidden" to "false"),
                props.map { (name, value) ->
                    XmlNode("property", linkedMapOf(
                        "name" to name,
                        "type" to if (value.startsWith("#")) "color" else if (value == "true" || value == "false") "bool" else "float",
                        "value" to value,
                    ))
                },
            )
            changes += AssistantChange(layer.label, AssistantField.Effect, "-", "${action.effect.id} ${number(action.amount)}")
            next.update(layerId) { it.addEffect(node) }
        }
        is AssistantAction.RemoveEffect -> {
            val layer = next.layer(action.layerId)
            val index = layer?.effects?.indexOfFirst { it["gen"] == null && it["id"] == "absent.${action.effectId}" } ?: -1
            if (layer == null || index < 0) throw AssistantRefused(AssistantRefusal.BadValue, action.effectId)
            changes += AssistantChange(layer.label, AssistantField.Effect, action.effectId, "-")
            next.update(action.layerId) { it.removeEffect(index) }
        }
        is AssistantAction.SetBlend -> {
            val layer = next.layer(action.layerId) ?: throw AssistantRefused(AssistantRefusal.UnknownLayer, action.layerId.toString())
            changes += AssistantChange(layer.label, AssistantField.Blend, layer.blend, action.blend)
            next.update(action.layerId) { it.withBlend(action.blend) }
        }
        else -> next
    }

    private fun applyEdit(
        next: Scene, original: Scene, playheadMs: Int, action: AssistantAction, changes: MutableList<AssistantChange>,
    ): Scene {
        val layerId = when (action) {
            is AssistantAction.SetText -> action.layerId
            is AssistantAction.SetColor -> action.layerId
            is AssistantAction.SetTextSize -> action.layerId
            is AssistantAction.SetSize -> action.layerId
            is AssistantAction.SetPosition -> action.layerId
            is AssistantAction.SetRotation -> action.layerId
            is AssistantAction.SetOpacity -> action.layerId
            is AssistantAction.SetTiming -> action.layerId
            else -> return next
        }
        val layer = original.layer(layerId) ?: return next
        val sampled = layer.at(playheadMs, original.fps, drawn = true)
        fun keyMs(ref: PropRef): Int? = playheadMs.takeIf { layer.element(ref)?.isKeyframed == true }
        return next.update(layerId, playheadMs, drawn = true) { current ->
            when (action) {
                is AssistantAction.SetText -> current.withContent(action.text).also {
                    changes += AssistantChange(layer.label, AssistantField.Text, layer.content, action.text)
                }
                is AssistantAction.SetColor -> current.withFill("color", action.color).also {
                    changes += AssistantChange(
                        layer.label, AssistantField.Color, formatColor(sampled.fillColor), formatColor(action.color),
                        keyMs(PropRef.FillColor), gradientToSolid = layer.fillType == "gradient",
                    )
                }
                is AssistantAction.SetTextSize -> current.withTextSize(action.size).also {
                    changes += AssistantChange(layer.label, AssistantField.TextSize, number(sampled.textSize), number(action.size))
                }
                is AssistantAction.SetSize -> shapeSized(current, action.width, action.height).also {
                    val before = layer.prop("size")?.takeIf { it.size >= 2 }
                        ?.let { "${number(it[0])}x${number(it[1])}" } ?: "-"
                    changes += AssistantChange(layer.label, AssistantField.Size, before, "${number(action.width)}x${number(action.height)}")
                }
                is AssistantAction.SetPosition -> current.withTransform("location", action.x, action.y, sampled.location[2]).also {
                    changes += AssistantChange(
                        layer.label, AssistantField.Position,
                        "${number(sampled.location[0])}, ${number(sampled.location[1])}",
                        "${number(action.x)}, ${number(action.y)}", keyMs(PropRef.Location),
                    )
                }
                is AssistantAction.SetRotation -> current.withRotation(action.degrees).also {
                    changes += AssistantChange(
                        layer.label, AssistantField.Rotation, "${number(sampled.rotation)}°",
                        "${number(action.degrees)}°", keyMs(PropRef.Rotation),
                    )
                }
                is AssistantAction.SetOpacity -> current.withTransform("opacity", action.opacity).also {
                    changes += AssistantChange(layer.label, AssistantField.Opacity, number(sampled.opacity), number(action.opacity), keyMs(PropRef.Opacity))
                }
                is AssistantAction.SetTiming -> {
                    val start = action.startMs ?: layer.startTime
                    val duration = action.durationMs ?: (layer.endTime - layer.startTime)
                    current.withTimes(start, start + duration).also {
                        changes += AssistantChange(
                            layer.label, AssistantField.Timing,
                            "${layer.startTime}–${layer.endTime} ms", "$start–${start + duration} ms",
                        )
                    }
                }
            }
        }
    }

    private fun textLayer(id: Long, action: AssistantAction.CreateText): Layer =
        Layer(XmlNode(
            "text",
            linkedMapOf(
                "id" to "$id", "label" to action.name,
                "startTime" to "${action.startMs}", "endTime" to "${action.startMs + action.durationMs}",
                "fillType" to "color", "mediaFillMode" to "fill", "size" to formatFloats(floatArrayOf(action.size)),
                "font" to "googlefonts?name=Roboto&weight=400", "wrapWidth" to "1024", "align" to "center",
                "textMetrics" to "pixel",
            ),
        ))
            .withTransform("location", action.x, action.y, 0f)
            .withRotation(action.rotation)
            .withTransform("opacity", action.opacity)
            .withFill("color", action.color)
            .withContent(action.text)

    private fun shapeLayer(id: Long, action: AssistantAction.CreateShape): Layer {
        val (shapeId, children) = when (action.shape) {
            "rectangle" -> ".rect" to listOf(prop("size", "vec2", action.width, action.height))
            "rounded-rectangle" -> ".roundrect" to listOf(
                prop("size", "vec2", action.width, action.height),
                prop("cornerRadius", "float", minOf(action.width, action.height) / 4f),
            )
            "circle" -> ".circle" to listOf(prop("size", "vec2", action.width, action.height))
            "plus" -> ".plus" to listOf(
                prop("size", "vec2", action.width, action.height),
                prop("stemSize", "float", minOf(action.width, action.height) / 2f),
            )
            "triangle" -> ".triangle" to listOf(
                prop("p1", "vec2", -action.width / 2f, action.height / 2f),
                prop("p2", "vec2", 0f, -action.height / 2f),
                prop("p3", "vec2", action.width / 2f, action.height / 2f),
                XmlNode("property", linkedMapOf("name" to "closed", "type" to "bool", "value" to "true")),
            )
            "star" -> ".star" to listOf(
                prop("pointCount", "float", 5f),
                prop("outerRadius", "float", max(action.width, action.height) / 2f),
                prop("innerRadius", "float", max(action.width, action.height) * 0.28f),
                prop("offsetAngle", "float", 0f),
            )
            "polygon" -> ".poly" to listOf(
                prop("sideCount", "float", 6f),
                prop("radius", "float", max(action.width, action.height) / 2f),
                prop("offsetAngle", "float", 0f),
            )
            else -> ".wideline" to listOf(
                prop("start", "vec2", -action.width / 2f, 0f),
                prop("end", "vec2", action.width / 2f, 0f),
                prop("lineWidth", "float", action.height),
            )
        }
        return Layer(XmlNode(
            "shape",
            linkedMapOf(
                "id" to "$id", "label" to action.name,
                "startTime" to "${action.startMs}", "endTime" to "${action.startMs + action.durationMs}",
                "fillType" to "color", "mediaFillMode" to "fill", "s" to shapeId,
            ),
            listOf(
                XmlNode("transform", children = listOf(
                    XmlNode("location", mapOf("value" to formatFloats(floatArrayOf(action.x, action.y, 0f)))),
                )),
                XmlNode("fillColor", mapOf("value" to formatColor(action.color))),
            ) + children,
        ))
            .withRotation(action.rotation)
            .withTransform("opacity", action.opacity)
    }

    private fun shapeSized(layer: Layer, width: Float, height: Float): Layer = when (layer.shape) {
        ".triangle" -> layer
            .withProp("p1", "vec2", -width / 2f, height / 2f)
            .withProp("p2", "vec2", 0f, -height / 2f)
            .withProp("p3", "vec2", width / 2f, height / 2f)
        ".star" -> layer
            .withProp("outerRadius", "float", max(width, height) / 2f)
            .withProp("innerRadius", "float", max(width, height) * 0.28f)
        ".poly" -> layer.withProp("radius", "float", max(width, height) / 2f)
        ".wideline" -> layer
            .withProp("start", "vec2", -width / 2f, 0f)
            .withProp("end", "vec2", width / 2f, 0f)
            .withProp("lineWidth", "float", height)
        else -> layer.withProp("size", "vec2", width, height)
    }

    private fun prop(name: String, type: String, vararg values: Float): XmlNode =
        XmlNode("property", linkedMapOf("name" to name, "type" to type, "value" to formatFloats(values)))

    private fun createMotions(item: JSONObject): List<AssistantMotion> = listOfNotNull(
        motionOrNull("in", item, "motionIn", "motionInMs"),
        motionOrNull("out", item, "motionOut", "motionOutMs"),
        motionOrNull("loop", item, "motionLoop", "motionLoopMs"),
    )

    private fun motionOrNull(slot: String, item: JSONObject, idKey: String, msKey: String): AssistantMotion? {
        if (!item.has(idKey) || item.isNull(idKey) || item.optString(idKey).isBlank()) return null
        return motion(slot, item, idKey, msKey)
    }

    private fun motion(slot: String, item: JSONObject, idKey: String, msKey: String): AssistantMotion {
        val motionSlot = when (slot) {
            "in" -> MotionSlot.In
            "out" -> MotionSlot.Out
            "loop" -> MotionSlot.Loop
            else -> throw AssistantRefused(AssistantRefusal.BadValue, "slot")
        }
        val motionId = if (item.isNull(idKey)) null else item.optString(idKey).ifBlank { null }
        val known = if (motionSlot == MotionSlot.Loop) {
            motionId == null || Animations.Loops.any { it.first == motionId }
        } else {
            motionId == null || Animations.find(motionId) != null
        }
        if (!known) throw AssistantRefused(AssistantRefusal.UnknownMotion, motionId ?: "")
        val ms = if (item.has(msKey) && !item.isNull(msKey)) integer(item, msKey) else 500
        val range = if (motionSlot == MotionSlot.Loop) LOOP_MIN_MS..LOOP_MAX_MS else MOTION_MIN_MS..MOTION_MAX_MS
        if (ms !in range) throw AssistantRefused(AssistantRefusal.OutOfRange, "motion")
        return AssistantMotion(motionSlot, motionId, ms)
    }

    private fun layerId(item: JSONObject): Long {
        if (!item.has("layerId") || item.isNull("layerId")) throw AssistantRefused(AssistantRefusal.BadValue, "layerId")
        val value = number(item, "layerId")
        if (value !in 0.0..1.0e15 || value != value.toLong().toDouble()) {
            throw AssistantRefused(AssistantRefusal.BadValue, "layerId")
        }
        return value.toLong()
    }

    private fun positionRange(scene: Scene, x: Double, y: Double, type: String) {
        if (x !in -scene.width.toDouble()..2.0 * scene.width || y !in -scene.height.toDouble()..2.0 * scene.height) {
            throw AssistantRefused(AssistantRefusal.OutOfRange, type)
        }
    }

    private fun timingRange(startMs: Int, durationMs: Int, type: String) {
        if (startMs !in 0..60_000 || durationMs !in 100..60_000 || startMs + durationMs > 120_000) {
            throw AssistantRefused(AssistantRefusal.OutOfRange, type)
        }
    }

    private val schemaFields = setOf(
        "type", "layerId", "name", "text", "shape", "color", "size", "width", "height",
        "x", "y", "rotation", "opacity", "startMs", "durationMs", "slot", "motionId", "ms",
        "motionIn", "motionInMs", "motionOut", "motionOutMs", "motionLoop", "motionLoopMs",
    )

    private fun keys(item: JSONObject, allowed: Set<String>) {
        val bad = item.keys().asSequence().firstOrNull { it !in allowed && it !in schemaFields && !item.isNull(it) }
        if (bad != null) throw AssistantRefused(AssistantRefusal.BadValue, "${item.optString("type")}:$bad")
    }

    internal fun normalize(text: String): String =
        java.text.Normalizer.normalize(text.trim().lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")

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

    private fun optText(item: JSONObject, name: String, maxLength: Int): String {
        val text = if (item.isNull(name)) "" else item.optString(name).trim()
        if (text.length > maxLength) throw AssistantRefused(AssistantRefusal.OutOfRange, name)
        return text
    }

    private fun optColor(item: JSONObject): Int? {
        if (!item.has("color") || item.isNull("color") || item.optString("color").isBlank()) return null
        return color(item.optString("color")) ?: throw AssistantRefused(AssistantRefusal.BadValue, "color")
    }

    private fun optNumber(item: JSONObject, name: String, fallback: Double): Double =
        if (!item.has(name) || item.isNull(name)) fallback else number(item, name)

    private fun optInteger(item: JSONObject, name: String, fallback: Int): Int =
        if (!item.has(name) || item.isNull(name)) fallback else integer(item, name)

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
