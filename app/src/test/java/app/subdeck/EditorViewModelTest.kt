package app.subdeck

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EditorViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var vm: EditorViewModel
    private val autosave get() = File(app.filesDir, "autosave.ass")

    @Before fun setUp() { vm = EditorViewModel(app); open("a.ass", ScreensTest.SAMPLE) }

    private fun open(name: String, text: String): Uri {
        val uri = Uri.parse("content://test/$name")
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { text.byteInputStream() }
        vm.openSubtitle(uri)
        awaitMain { vm.fileUri == uri }
        return uri
    }
    private fun ids() = vm.doc.events.map { it.id }

    @Test fun longPressSelectsOnlyThatLine() {
        vm.toggleSelect(ids()[4])
        assertEquals(setOf(ids()[4]), vm.selection)
        vm.clearSelection(); vm.select(ids()[2]); vm.toggleSelect(ids()[2])
        assertEquals("долгое нажатие на текущую строку тоже выделяет", setOf(ids()[2]), vm.selection)
    }

    @Test fun undoOfDeleteKeepsLaterEdits() {
        val before = vm.doc.events
        vm.deleteWithUndo(before[1].id)
        val snack = vm.snack!!
        vm.setText(before[3].id, "новое")
        snack.onAction()
        assertEquals(before.map { it.id }, ids())
        assertEquals("новое", vm.doc.events[3].text)
    }

    @Test fun bulkDeleteCanBeUndoneFromSnack() {
        val before = ids()
        vm.toggleSelect(before[0]); vm.toggleSelect(before[2]); vm.deleteSelected()
        assertEquals(before.size - 2, ids().size)
        vm.snack!!.onAction()
        assertEquals(before, ids())
    }

    @Test fun undoBackToSavedStateIsNotDirty() {
        vm.setText(ids()[0], "x"); assertTrue(vm.dirty)
        vm.undo(); assertFalse(vm.dirty)
    }

    @Test fun goingToBackgroundAutosavesImmediately() {
        vm.setText(ids()[0], "правка перед сворачиванием")
        vm.pauseForBackground()
        awaitMain(2000) { autosave.exists() && "правка перед сворачиванием" in autosave.readText() }
    }

    @Test fun openingFromOutsideDoesNotDropUnsavedWork() {
        vm.setText(ids()[0], "не потеряй")
        vm.openExternal(Uri.parse("content://test/other.ass"))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("не потеряй", vm.doc.events[0].text)
        assertEquals("content://test/other.ass", vm.pendingOpen.toString())
    }

    @Test fun failedSaveKeepsAutosaveAndDirty() {
        shadowOf(app.contentResolver).registerOutputStream(vm.fileUri!!, object : OutputStream() {
            override fun write(b: Int) = throw IOException("нет места")
            override fun write(b: ByteArray, off: Int, len: Int) = throw IOException("нет места")
        })
        vm.setText(ids()[0], "важное"); vm.message = null
        vm.save(); awaitMain { vm.message != null }
        assertTrue(vm.message!!, "Ошибка" in vm.message!!)
        assertTrue(vm.dirty)
        assertTrue("важное" in autosave.readText())
    }

    @Test fun savingSrtWithActorsWarns() {
        open("b.srt", "1\n00:00:01,000 --> 00:00:02,000\nПривет\n")
        assertFalse(vm.srtWouldLoseData)
        vm.setActor(ids()[0], "Иванов")
        assertTrue(vm.srtWouldLoseData)
    }

    @Test fun savedFileIsReadableAndClean() {
        val out = ByteArrayOutputStream()
        shadowOf(app.contentResolver).registerOutputStream(vm.fileUri!!, out)
        vm.setText(ids()[0], "Готово"); vm.save(); awaitMain { !vm.dirty }
        assertTrue("Готово" in out.toString("UTF-8"))
    }

    @Test fun distributionDraftSurvivesTabsButNotAnotherFile() {
        vm.distribution["Иванов"] = "Петров"
        vm.screen = Screen.STYLES; vm.screen = Screen.DISTRIBUTION
        assertEquals("Петров", vm.distribution["Иванов"])
        open("c.ass", ScreensTest.SAMPLE)
        assertTrue(vm.distribution.isEmpty())
    }
}
