package app.absentmotion

import app.absentmotion.library.AnimationPreset
import app.absentmotion.library.AnimationPresetStore
import app.absentmotion.library.animationPresetScene
import app.absentmotion.library.insertAnimationPreset
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import java.io.File
import java.nio.file.Files
import org.junit.Test

class AnimationPresetTest {
    private fun layer(id: Long, label: String, start: Int, end: Int) = Layer(
        XmlNode(
            "text",
            linkedMapOf(
                "id" to "$id", "label" to label, "startTime" to "$start", "endTime" to "$end",
                "parent" to "99",
            ),
        ),
    )

    @Test fun savesLayersNormalizedAndInsertsAtPlayhead() {
        val source = Scene.create("Project", 1080, 1920, 30, 0)
            .add(layer(1, "FREY", 1000, 2000))
            .add(layer(2, "Pop", 1500, 2500))
        val presetScene = animationPresetScene(source, source.layers, "Pop FREY")!!
        check(presetScene.node["type"] == "animationPreset")
        check(presetScene.layers.map { it.startTime } == listOf(0, 500)) { presetScene.layers.map { it.startTime }.toString() }
        check(presetScene.layers.all { it.node["parent"] == null })

        val dir = Files.createTempDirectory("animation-presets").toFile()
        try {
            val store = AnimationPresetStore(dir)
            val saved = store.save(presetScene)
            check(store.list().single().title == "Pop FREY")
            store.rename(saved.id, "Meu pop")
            check(store.load(saved.id)?.title == "Meu pop")

            val target = Scene.create("Other", 1080, 1920, 30, 0).add(layer(1, "Existing", 0, 3000))
            val inserted = target.insertAnimationPreset(AnimationPreset(saved.id, store.load(saved.id)!!.scene), 4000)
            check(inserted.layers.size == 3)
            check(inserted.layers.drop(1).map { it.startTime } == listOf(4000, 4500))
            check(inserted.layers.map { it.id }.toSet().size == 3)

            check(store.delete(saved.id))
            check(store.list().isEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun emptySelectionDoesNotSave() {
        val source = Scene.create("Project", 1080, 1920, 30, 0)
        check(animationPresetScene(source, emptyList(), "Nope") == null)
        check(File("x").name == "x")
    }
}
