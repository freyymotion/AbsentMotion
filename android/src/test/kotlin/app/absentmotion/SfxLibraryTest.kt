package app.absentmotion

import app.absentmotion.library.SfxFilter
import app.absentmotion.library.SfxLibraryStore
import app.absentmotion.library.isSfxFile
import app.absentmotion.library.visibleSfx
import java.io.File
import java.nio.file.Files
import org.junit.Test

class SfxLibraryTest {
    @Test fun importsFavoritesRecentsAndSearch() {
        val dir = Files.createTempDirectory("sfx-library").toFile()
        try {
            val store = SfxLibraryStore(File(dir, "lib"))
            val whoosh = File(dir, "whoosh rápido.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val click = File(dir, "click.wav").apply { writeBytes(byteArrayOf(4, 5)) }
            val a = store.add("Whoosh rápido", whoosh, 800)!!
            val b = store.add("Click", click, 120)!!
            check(store.list().size == 2)
            check(store.fileFor(a).isFile)

            store.setFavorite(b.id, true)
            store.markUsed(a.id, at = 1000)
            store.markUsed(b.id, at = 2000)

            val all = store.list()
            check(all.visibleSfx("whoosh rapido", SfxFilter.All).map { it.id } == listOf(a.id))
            check(all.visibleSfx("", SfxFilter.Favorites).map { it.id } == listOf(b.id))
            check(all.visibleSfx("", SfxFilter.Recents).map { it.id } == listOf(b.id, a.id))
            check(all.visibleSfx("", SfxFilter.All).first().id == b.id)

            store.delete(a.id)
            check(store.list().map { it.id } == listOf(b.id))
            check(!store.fileFor(a).exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun recognizesAudioFilesOnly() {
        check(isSfxFile("whoosh.mp3"))
        check(isSfxFile("som", "audio/ogg"))
        check(!isSfxFile("foto.png", "image/png"))
        check(!isSfxFile("projeto.xml"))
    }
}
