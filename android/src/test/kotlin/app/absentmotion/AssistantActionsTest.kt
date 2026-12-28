package app.absentmotion

import app.absentmotion.assistant.AssistantActions
import app.absentmotion.assistant.AssistantField
import app.absentmotion.assistant.AssistantRefusal
import app.absentmotion.assistant.AssistantRefused
import app.absentmotion.model.Layer
import app.absentmotion.model.MotionSlot
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.content
import app.absentmotion.model.formatFloats
import app.absentmotion.model.keyframes
import app.absentmotion.model.motion
import app.absentmotion.model.textSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AssistantActionsTest {
    private fun textLayer(animatedOpacity: Boolean = false, gradientFill: Boolean = false): XmlNode {
        val opacity = if (animatedOpacity) {
            XmlNode("opacity", children = listOf(
                XmlNode("kf", linkedMapOf("t" to "0", "v" to "1.000000")),
                XmlNode("kf", linkedMapOf("t" to "1", "v" to "0.200000")),
            ))
        } else {
            XmlNode("opacity", linkedMapOf("value" to "1.000000"))
        }
        return XmlNode(
            "text",
            linkedMapOf("id" to "7", "startTime" to "1000", "endTime" to "3000", "size" to "48.000000", "fillType" to if (gradientFill) "gradient" else "color"),
            listOf(
                XmlNode("content", text = "Ola"),
                XmlNode("fillColor", linkedMapOf("value" to "#ffffffff")),
                XmlNode("transform", children = listOf(
                    XmlNode("location", linkedMapOf("value" to formatFloats(floatArrayOf(540f, 960f, 0f)))),
                    XmlNode("scale", linkedMapOf("value" to formatFloats(floatArrayOf(1f, 1f)))),
                    XmlNode("rotation", linkedMapOf("value" to "0.000000")),
                    opacity,
                )),
            ),
        )
    }

    private fun scene(layer: XmlNode = textLayer()): Scene = Scene(
        XmlNode("scene", linkedMapOf("width" to "1080", "height" to "1920", "fps" to "30", "totalTime" to "5000"), listOf(layer)),
    )

    private fun refused(raw: String, scene: Scene = scene()): AssistantRefusal = try {
        AssistantActions.parse(raw, scene, scene.layer(7)!!, scene.totalTime)
        fail("expected refusal")
        AssistantRefusal.Empty
    } catch (e: AssistantRefused) {
        e.refusal
    }

    @Test fun summaryIsMinimal() {
        val scene = scene()
        val summary = AssistantActions.summary(scene.totalTime, scene.fps, null, scene, scene.layer(7)!!, 1250)
        assertEquals(5000, summary.getJSONObject("project").getInt("durationMs"))
        assertEquals(30, summary.getJSONObject("project").getInt("fps"))
        assertTrue(summary.isNull("group"))
        assertEquals("Ola", summary.getJSONObject("layer").getString("text"))
        val canvas = summary.getJSONObject("canvas")
        assertEquals(1080, canvas.getInt("width"))
        assertEquals(1920, canvas.getInt("height"))
        val coordinates = canvas.getJSONObject("coordinates")
        assertEquals("top-left", coordinates.getString("origin"))
        assertEquals("right", coordinates.getString("xAxis"))
        assertEquals("down", coordinates.getString("yAxis"))
        assertEquals("canvas pixels", coordinates.getString("unit"))
        assertEquals(0, coordinates.getJSONArray("visibleX").getInt(0))
        assertEquals(1080, coordinates.getJSONArray("visibleX").getInt(1))
        assertEquals(0, coordinates.getJSONArray("visibleY").getInt(0))
        assertEquals(1920, coordinates.getJSONArray("visibleY").getInt(1))
        assertEquals(540.0, coordinates.getJSONObject("center").getDouble("x"), 0.0)
        assertEquals(960.0, coordinates.getJSONObject("center").getDouble("y"), 0.0)
        assertFalse(summary.has("layers"))
    }

    @Test fun summaryNamesTheGroup() {
        val scene = scene()
        val summary = AssistantActions.summary(scene.totalTime, scene.fps, "Intro", scene, scene.layer(7)!!, 1250)
        assertEquals("Intro", summary.getJSONObject("group").getString("name"))
    }

    @Test fun unknownActionIsRefused() {
        assertEquals(AssistantRefusal.UnknownAction, refused("""{"actions":[{"type":"delete_layer"}]}"""))
    }

    @Test fun emptyAndDuplicateAreRefused() {
        assertEquals(AssistantRefusal.Empty, refused("""{"actions":[]}"""))
        assertEquals(
            AssistantRefusal.Duplicate,
            refused("""{"actions":[{"type":"set_opacity","opacity":0.5},{"type":"set_opacity","opacity":0.2}]}"""),
        )
    }

    @Test fun badValuesAreRefused() {
        assertEquals(AssistantRefusal.BadValue, refused("""{"actions":[{"type":"set_color","color":"red"}]}"""))
        assertEquals(AssistantRefusal.OutOfRange, refused("""{"actions":[{"type":"set_opacity","opacity":2}]}"""))
        assertEquals(AssistantRefusal.OutOfRange, refused("""{"actions":[{"type":"set_text_size","size":0}]}"""))
        assertEquals(AssistantRefusal.OutOfRange, refused("""{"actions":[{"type":"set_position","x":99999,"y":0}]}"""))
        assertEquals(AssistantRefusal.OutOfRange, refused("""{"actions":[{"type":"set_duration","durationMs":99999}]}"""))
        assertEquals(AssistantRefusal.UnknownMotion, refused("""{"actions":[{"type":"set_motion","slot":"in","motionId":"nope","ms":500}]}"""))
        assertEquals(AssistantRefusal.BadValue, refused("""{"actions":[{"type":"set_text","text":"oi","extra":1}]}"""))
        assertEquals(AssistantRefusal.BadValue, refused("not json"))
    }

    @Test fun appliesEveryAllowedAction() {
        val scene = scene()
        val raw = """{"actions":[
            {"type":"set_text","text":"Novo"},
            {"type":"set_color","color":"#FF0000"},
            {"type":"set_text_size","size":64},
            {"type":"set_position","x":100,"y":200},
            {"type":"set_opacity","opacity":0.5},
            {"type":"set_duration","durationMs":1500},
            {"type":"set_motion","slot":"in","motionId":"fade","ms":400},
            {"type":"set_motion","slot":"out","motionId":null,"ms":500}
        ]}"""
        val actions = AssistantActions.parse(raw, scene, scene.layer(7)!!, scene.totalTime)
        val proposal = AssistantActions.propose(scene, scene.layer(7)!!, 1250, actions)
        val layer = proposal.scene.layer(7)!!
        assertEquals("Novo", layer.content)
        assertEquals(64f, layer.textSize, 0f)
        assertEquals(1000, layer.startTime)
        assertEquals(2500, layer.endTime)
        assertEquals("fade", layer.motion(MotionSlot.In)?.id)
        assertEquals(400, layer.motion(MotionSlot.In)?.ms)
        assertNull(layer.motion(MotionSlot.Out))
        assertEquals(8, proposal.changes.size)
        assertTrue(proposal.changes.none { it.keyframeMs != null })
        assertEquals("Ola", scene.layer(7)!!.content)
    }

    @Test fun animatedPropertyCreatesKeyframeAtPlayhead() {
        val scene = scene(textLayer(animatedOpacity = true))
        val actions = AssistantActions.parse(
            """{"actions":[{"type":"set_opacity","opacity":0.5}]}""",
            scene, scene.layer(7)!!, scene.totalTime,
        )
        val proposal = AssistantActions.propose(scene, scene.layer(7)!!, 2000, actions)
        val change = proposal.changes.single()
        assertEquals(AssistantField.Opacity, change.field)
        assertEquals(2000, change.keyframeMs)
        val keys = proposal.scene.layer(7)!!.node.child("transform")!!.child("opacity")!!.keyframes
        assertEquals(3, keys.size)
        assertTrue(keys.any { it.t == 0.5f && it.v.startsWith("0.500000") })
    }

    @Test fun gradientFillWarnsItBecomesSolidColor() {
        val scene = scene(textLayer(gradientFill = true))
        val summary = AssistantActions.summary(scene.totalTime, scene.fps, null, scene, scene.layer(7)!!, 1250)
        assertEquals("gradient", summary.getJSONObject("layer").getString("fillType"))
        val proposal = AssistantActions.propose(
            scene, scene.layer(7)!!, 1250,
            AssistantActions.parse("""{"actions":[{"type":"set_color","color":"#FF0000"}]}""", scene, scene.layer(7)!!, scene.totalTime),
        )
        assertTrue(proposal.changes.single().gradientToSolid)
        assertEquals("color", proposal.scene.layer(7)!!.fillType)
        val solid = scene()
        val solidProposal = AssistantActions.propose(
            solid, solid.layer(7)!!, 1250,
            AssistantActions.parse("""{"actions":[{"type":"set_color","color":"#FF0000"}]}""", solid, solid.layer(7)!!, solid.totalTime),
        )
        assertFalse(solidProposal.changes.single().gradientToSolid)
    }

    @Test fun motionReplacesTheSlotPreset() {
        val scene = scene()
        val first = AssistantActions.propose(
            scene, scene.layer(7)!!, 1250,
            AssistantActions.parse("""{"actions":[{"type":"set_motion","slot":"in","motionId":"fade","ms":400}]}""", scene, scene.layer(7)!!, scene.totalTime),
        ).scene
        val proposal = AssistantActions.propose(
            first, first.layer(7)!!, 1250,
            AssistantActions.parse("""{"actions":[{"type":"set_motion","slot":"in","motionId":"pop","ms":300}]}""", first, first.layer(7)!!, first.totalTime),
        )
        assertEquals("pop", proposal.scene.layer(7)!!.motion(MotionSlot.In)?.id)
        assertEquals("fade 400 ms", proposal.changes.single().before)
        assertEquals("pop 300 ms", proposal.changes.single().after)
        val layer: Layer = proposal.scene.layer(7)!!
        assertEquals(300, layer.motion(MotionSlot.In)?.ms)
    }
}
