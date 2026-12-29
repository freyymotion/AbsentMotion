package app.absentmotion

import app.absentmotion.assistant.AssistantActions
import app.absentmotion.assistant.AssistantField
import app.absentmotion.assistant.AssistantRefusal
import app.absentmotion.assistant.AssistantRefused
import app.absentmotion.model.Layer
import app.absentmotion.model.MotionSlot
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.assistant.AssistantManual
import app.absentmotion.model.blend
import app.absentmotion.model.content
import app.absentmotion.model.effects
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
    private fun textLayer(id: String = "7", animatedOpacity: Boolean = false, gradientFill: Boolean = false): XmlNode {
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
            linkedMapOf(
                "id" to id, "label" to "Texto $id", "startTime" to "1000", "endTime" to "3000",
                "size" to "48.000000", "fillType" to if (gradientFill) "gradient" else "color",
            ),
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

    private fun shapeLayer(): XmlNode = XmlNode(
        "shape",
        linkedMapOf(
            "id" to "9", "label" to "Caixa", "startTime" to "0", "endTime" to "4000",
            "fillType" to "color", "s" to ".roundrect",
        ),
        listOf(
            XmlNode("transform", children = listOf(
                XmlNode("location", linkedMapOf("value" to formatFloats(floatArrayOf(540f, 960f, 0f)))),
                XmlNode("opacity", linkedMapOf("value" to "1.000000")),
            )),
            XmlNode("fillColor", linkedMapOf("value" to "#ff0000ff")),
            XmlNode("property", linkedMapOf("name" to "size", "type" to "vec2", "value" to "200.000000,100.000000")),
        ),
    )

    private fun scene(vararg layers: XmlNode = arrayOf(textLayer())): Scene = Scene(
        XmlNode(
            "scene",
            linkedMapOf("width" to "1080", "height" to "1920", "fps" to "30", "totalTime" to "5000"),
            layers.toList(),
        ),
    )

    private fun refused(raw: String, scene: Scene = scene()): AssistantRefusal = try {
        AssistantActions.parse(raw, scene, scene.totalTime, 1250)
        fail("expected refusal")
        AssistantRefusal.Empty
    } catch (e: AssistantRefused) {
        e.refusal
    }

    @Test fun summaryListsLayersWithoutMediaOrXml() {
        val scene = scene(textLayer(), shapeLayer())
        val summary = AssistantActions.summary(scene.totalTime, scene.fps, null, scene, 7, 1250)
        assertEquals(5000, summary.getJSONObject("project").getInt("durationMs"))
        assertEquals(1080, summary.getJSONObject("canvas").getInt("width"))
        assertEquals("top-left", summary.getJSONObject("canvas").getJSONObject("coordinates").getString("origin"))
        val layers = summary.getJSONArray("layers")
        assertEquals(2, layers.length())
        assertEquals("Ola", layers.getJSONObject(0).getString("text"))
        assertTrue(layers.getJSONObject(0).getBoolean("selected"))
        assertEquals("shape", layers.getJSONObject(1).getString("kind"))
        assertEquals(200.0, layers.getJSONObject(1).getDouble("width"), 0.0)
        assertFalse(summary.toString().contains("media"))
        assertFalse(summary.toString().contains("<scene"))
        assertTrue(summary.getJSONArray("shapes").length() >= 8)
        assertTrue(summary.getJSONArray("loopPresets").length() > 0)
    }

    @Test fun createsThreeWordsInSequence() {
        val scene = scene()
        val raw = """{"actions":[
            {"type":"create_text","name":"Um","text":"UM","color":"#4285F4","size":120,"x":540,"y":800,"startMs":0,"durationMs":3000,"motionIn":"fade","motionInMs":400},
            {"type":"create_text","name":"Dois","text":"DOIS","color":"#EA4335","size":120,"x":540,"y":960,"startMs":400,"durationMs":2600,"motionIn":"slide-up","motionInMs":400},
            {"type":"create_text","name":"Tres","text":"TRES","color":"#FBBC04","size":120,"x":540,"y":1120,"startMs":800,"durationMs":2200,"motionIn":"pop","motionInMs":300,"motionLoop":"float","motionLoopMs":2000}
        ]}"""
        val proposal = AssistantActions.propose(scene, 0, AssistantActions.parse(raw, scene, scene.totalTime, 0))
        val created = proposal.scene.layers.filter { it.id != 7L }
        assertEquals(3, created.size)
        assertEquals(listOf("UM", "DOIS", "TRES"), created.map { it.content })
        assertEquals(listOf(0, 400, 800), created.map { it.startTime })
        assertEquals("fade", created[0].motion(MotionSlot.In)?.id)
        assertEquals("float", created[2].motion(MotionSlot.Loop)?.id)
        assertEquals(3, proposal.changes.count { it.field == AssistantField.Created })
        assertEquals(1, scene.layers.size)
    }

    @Test fun createsShape() {
        val scene = scene()
        val raw = """{"actions":[{"type":"create_shape","name":"Bolinha","shape":"circle","width":240,"height":240,"color":"#34A853","x":540,"y":600,"startMs":0,"durationMs":2000,"motionIn":"pop","motionInMs":350}]}"""
        val proposal = AssistantActions.propose(scene, 0, AssistantActions.parse(raw, scene, scene.totalTime, 0))
        val shape = proposal.scene.layers.single { it.kind == "shape" }
        assertEquals(".circle", shape.shape)
        assertEquals("Bolinha", shape.label)
        assertEquals(240f, shape.prop("size")!![0], 0f)
        assertEquals("pop", shape.motion(MotionSlot.In)?.id)
    }

    @Test fun editsLayerThatIsNotSelected() {
        val scene = scene(textLayer(), textLayer(id = "8"), shapeLayer())
        val raw = """{"actions":[
            {"type":"set_text","layerId":8,"text":"Novo"},
            {"type":"set_rotation","layerId":8,"rotation":-8},
            {"type":"set_timing","layerId":8,"startMs":500,"durationMs":1500},
            {"type":"set_size","layerId":9,"width":400,"height":160},
            {"type":"set_motion","layerId":9,"slot":"loop","motionId":"pulse","ms":1200}
        ]}"""
        val proposal = AssistantActions.propose(scene, 1250, AssistantActions.parse(raw, scene, scene.totalTime, 1250))
        assertEquals("Ola", proposal.scene.layer(7)!!.content)
        assertEquals("Novo", proposal.scene.layer(8)!!.content)
        assertEquals(-8f, proposal.scene.layer(8)!!.rotation, 0.01f)
        assertEquals(500, proposal.scene.layer(8)!!.startTime)
        assertEquals(2000, proposal.scene.layer(8)!!.endTime)
        assertEquals(400f, proposal.scene.layer(9)!!.prop("size")!![0], 0f)
        assertEquals("pulse", proposal.scene.layer(9)!!.motion(MotionSlot.Loop)?.id)
        assertTrue(proposal.changes.all { it.layerName.isNotBlank() })
    }

    @Test fun capsAndUnknownAreRefused() {
        assertEquals(AssistantRefusal.UnknownAction, refused("""{"actions":[{"type":"delete_layer","layerId":7}]}"""))
        assertEquals(AssistantRefusal.Empty, refused("""{"actions":[]}"""))
        val manyCreates = (1..13).joinToString(",") { """{"type":"create_text","text":"W$it"}""" }
        assertEquals(AssistantRefusal.TooMany, refused("""{"actions":[$manyCreates]}"""))
        val manyActions = (1..25).joinToString(",") { """{"type":"create_shape","shape":"circle"}""" }
        assertEquals(AssistantRefusal.TooMany, refused("""{"actions":[$manyActions]}"""))
        assertEquals(AssistantRefusal.UnknownLayer, refused("""{"actions":[{"type":"set_opacity","layerId":99,"opacity":0.5}]}"""))
        assertEquals(
            AssistantRefusal.Duplicate,
            refused("""{"actions":[{"type":"set_opacity","layerId":7,"opacity":0.5},{"type":"set_opacity","layerId":7,"opacity":0.2}]}"""),
        )
    }

    @Test fun badValuesAreRefused() {
        assertEquals(AssistantRefusal.BadValue, refused("""{"actions":[{"type":"set_color","layerId":7,"color":"red"}]}"""))
        assertEquals(AssistantRefusal.OutOfRange, refused("""{"actions":[{"type":"set_opacity","layerId":7,"opacity":2}]}"""))
        assertEquals(AssistantRefusal.OutOfRange, refused("""{"actions":[{"type":"set_text_size","layerId":7,"size":0}]}"""))
        assertEquals(AssistantRefusal.OutOfRange, refused("""{"actions":[{"type":"set_position","layerId":7,"x":99999,"y":0}]}"""))
        assertEquals(AssistantRefusal.OutOfRange, refused("""{"actions":[{"type":"set_timing","layerId":7,"durationMs":999999}]}"""))
        assertEquals(AssistantRefusal.UnknownMotion, refused("""{"actions":[{"type":"set_motion","layerId":7,"slot":"in","motionId":"nope","ms":500}]}"""))
        assertEquals(AssistantRefusal.UnknownMotion, refused("""{"actions":[{"type":"set_motion","layerId":7,"slot":"loop","motionId":"fade","ms":500}]}"""))
        assertEquals(AssistantRefusal.BadValue, refused("""{"actions":[{"type":"create_shape","shape":"banana"}]}"""))
        assertEquals(AssistantRefusal.BadValue, refused("""{"actions":[{"type":"set_text","layerId":7,"text":"oi","extra":1}]}"""))
        assertEquals(AssistantRefusal.BadValue, refused("not json"))
        val withShape = scene(textLayer(), shapeLayer())
        assertEquals(
            AssistantRefusal.WrongKind,
            refused("""{"actions":[{"type":"set_text","layerId":9,"text":"oi"}]}""", withShape),
        )
    }

    @Test fun appliesEveryAllowedEditAction() {
        val scene = scene()
        val raw = """{"actions":[
            {"type":"set_text","layerId":7,"text":"Novo"},
            {"type":"set_color","layerId":7,"color":"#FF0000"},
            {"type":"set_text_size","layerId":7,"size":64},
            {"type":"set_position","layerId":7,"x":100,"y":200},
            {"type":"set_rotation","layerId":7,"rotation":12},
            {"type":"set_opacity","layerId":7,"opacity":0.5},
            {"type":"set_timing","layerId":7,"durationMs":1500},
            {"type":"set_motion","layerId":7,"slot":"in","motionId":"fade","ms":400},
            {"type":"set_motion","layerId":7,"slot":"out","motionId":null,"ms":500}
        ]}"""
        val proposal = AssistantActions.propose(scene, 1250, AssistantActions.parse(raw, scene, scene.totalTime, 1250))
        val layer = proposal.scene.layer(7)!!
        assertEquals("Novo", layer.content)
        assertEquals(64f, layer.textSize, 0f)
        assertEquals(1000, layer.startTime)
        assertEquals(2500, layer.endTime)
        assertEquals("fade", layer.motion(MotionSlot.In)?.id)
        assertNull(layer.motion(MotionSlot.Out))
        assertEquals(9, proposal.changes.size)
        assertTrue(proposal.changes.none { it.keyframeMs != null })
        assertEquals("Ola", scene.layer(7)!!.content)
    }

    @Test fun animatedPropertyCreatesKeyframeAtPlayhead() {
        val scene = scene(textLayer(animatedOpacity = true))
        val actions = AssistantActions.parse(
            """{"actions":[{"type":"set_opacity","layerId":7,"opacity":0.5}]}""",
            scene, scene.totalTime, 2000,
        )
        val proposal = AssistantActions.propose(scene, 2000, actions)
        val change = proposal.changes.single()
        assertEquals(AssistantField.Opacity, change.field)
        assertEquals(2000, change.keyframeMs)
        val keys = proposal.scene.layer(7)!!.node.child("transform")!!.child("opacity")!!.keyframes
        assertEquals(3, keys.size)
        assertTrue(keys.any { it.t == 0.5f && it.v.startsWith("0.500000") })
    }

    @Test fun gradientFillWarnsItBecomesSolidColor() {
        val scene = scene(textLayer(gradientFill = true))
        val summary = AssistantActions.summary(scene.totalTime, scene.fps, null, scene, 7, 1250)
        assertEquals("gradient", summary.getJSONArray("layers").getJSONObject(0).getString("fillType"))
        val proposal = AssistantActions.propose(
            scene, 1250,
            AssistantActions.parse("""{"actions":[{"type":"set_color","layerId":7,"color":"#FF0000"}]}""", scene, scene.totalTime, 1250),
        )
        assertTrue(proposal.changes.single().gradientToSolid)
        assertEquals("color", proposal.scene.layer(7)!!.fillType)
        val solid = scene()
        val solidProposal = AssistantActions.propose(
            solid, 1250,
            AssistantActions.parse("""{"actions":[{"type":"set_color","layerId":7,"color":"#FF0000"}]}""", solid, solid.totalTime, 1250),
        )
        assertFalse(solidProposal.changes.single().gradientToSolid)
    }

    @Test fun motionReplacesTheSlotPreset() {
        val scene = scene()
        val first = AssistantActions.propose(
            scene, 1250,
            AssistantActions.parse("""{"actions":[{"type":"set_motion","layerId":7,"slot":"in","motionId":"fade","ms":400}]}""", scene, scene.totalTime, 1250),
        ).scene
        val proposal = AssistantActions.propose(
            first, 1250,
            AssistantActions.parse("""{"actions":[{"type":"set_motion","layerId":7,"slot":"in","motionId":"pop","ms":300}]}""", first, first.totalTime, 1250),
        )
        assertEquals("pop", proposal.scene.layer(7)!!.motion(MotionSlot.In)?.id)
        assertEquals("fade 400 ms", proposal.changes.single().before)
        assertEquals("pop 300 ms", proposal.changes.single().after)
        val layer: Layer = proposal.scene.layer(7)!!
        assertEquals(300, layer.motion(MotionSlot.In)?.ms)
    }

    @Test fun popTextWithGlowEffectAndBlend() {
        val scene = scene()
        val raw = """{"actions":[
            {"type":"create_text","name":"Pop","text":"POP","size":120,"x":540,"y":960,"startMs":0,"durationMs":2000,"motionIn":"pop","motionInMs":400},
            {"type":"add_effect","name":"Pop","motionId":"lightglow","opacity":0.5,"color":"#FF00AA"},
            {"type":"add_effect","layerId":7,"motionId":"rgbsplit","opacity":0.4},
            {"type":"set_blend","layerId":7,"name":"screen"}
        ]}"""
        val proposal = AssistantActions.propose(scene, 0, AssistantActions.parse(raw, scene, scene.totalTime, 0))
        val created = proposal.scene.layers.first { it.label == "Pop" }
        assertEquals("pop", created.motion(MotionSlot.In)?.id)
        val glow = created.effects.single { it["id"] == "absent.lightglow" }
        assertEquals("3.000000", glow.children.first { it["name"] == "intensity" }["value"])
        assertEquals("#ffff00aa", glow.children.first { it["name"] == "color" }["value"])
        assertTrue(proposal.scene.layer(7)!!.effects.any { it["id"] == "absent.rgbsplit" })
        assertEquals("screen", proposal.scene.layer(7)!!.blend)
        assertEquals(2, proposal.changes.count { it.field == AssistantField.Effect })
        val removed = AssistantActions.propose(
            proposal.scene, 0,
            AssistantActions.parse(
                """{"actions":[{"type":"remove_effect","layerId":7,"motionId":"rgbsplit"}]}""",
                proposal.scene, proposal.scene.totalTime, 0,
            ),
        )
        assertTrue(removed.scene.layer(7)!!.effects.none { it["id"] == "absent.rgbsplit" })
    }

    @Test fun unknownEffectAndBadBlendRefused() {
        assertEquals(
            AssistantRefusal.UnknownEffect,
            refused("""{"actions":[{"type":"add_effect","layerId":7,"motionId":"nope","opacity":0.5}]}"""),
        )
        assertEquals(
            AssistantRefusal.BadValue,
            refused("""{"actions":[{"type":"set_blend","layerId":7,"name":"mask"}]}"""),
        )
    }

    @Test fun addEffectNormalizesModelSlips() {
        val scene = scene()
        val raw = """{"actions":[
            {"type":"create_text","name":"Texto FREY","text":"FREY","size":160,"x":540,"y":960,"startMs":0,"durationMs":2000,"motionIn":"pop","motionInMs":400},
            {"type":"add_effect","motionId":"glow","opacity":50,"startMs":0,"durationMs":2000}
        ]}"""
        val proposal = AssistantActions.propose(scene, 0, AssistantActions.parse(raw, scene, scene.totalTime, 0))
        val created = proposal.scene.layers.first { it.label == "Texto FREY" }
        val glow = created.effects.single { it["id"] == "absent.lightglow" }
        assertEquals("3.000000", glow.children.first { it["name"] == "intensity" }["value"])
        val byText = """{"actions":[
            {"type":"create_text","name":"Texto FREY","text":"FREY","size":160},
            {"type":"add_effect","name":"frey","motionId":"light-glow","opacity":0.5}
        ]}"""
        val second = AssistantActions.propose(scene, 0, AssistantActions.parse(byText, scene, scene.totalTime, 0))
        assertTrue(second.scene.layers.first { it.label == "Texto FREY" }.effects.any { it["id"] == "absent.lightglow" })
        val clamped = AssistantActions.propose(
            scene, 0,
            AssistantActions.parse("""{"actions":[{"type":"add_effect","layerId":7,"motionId":"blur","opacity":200}]}""", scene, scene.totalTime, 0),
        )
        assertTrue(clamped.scene.layer(7)!!.effects.any { it["id"] == "absent.blur" })
    }

    @Test fun manualTeachesSpacingPresetsAndEffects() {
        val manual = AssistantManual.manual()
        assertTrue(manual.contains("ESPAÇAMENTO DE LETRAS"))
        assertTrue(manual.contains("0.62 * size"))
        assertTrue(manual.contains("pop"))
        assertTrue(manual.contains("lightglow"))
        assertTrue(AssistantManual.effects.all { it.lo <= it.hi || it.id == "posterize" })
    }
}
