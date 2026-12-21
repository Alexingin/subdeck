package app.subdeck

import android.app.Application
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import app.subdeck.ui.App
import app.subdeck.ui.theme.SubDeckTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Крутит главный поток, пока фоновая работа (Dispatchers.IO) не вернёт результат. */
fun awaitMain(timeoutMs: Long = 10_000, cond: () -> Boolean) {
    val until = System.nanoTime() + timeoutMs * 1_000_000
    while (!cond()) {
        shadowOf(Looper.getMainLooper()).idle()
        check(System.nanoTime() < until) { "не дождались за $timeoutMs мс" }
        Thread.sleep(5)
    }
}

/** Каждый экран открывается на реальных данных и не падает; с -Pscreens сохраняются снимки. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xhdpi")
class ScreensTest {
    @get:Rule val rule = createComposeRule()
    private var ime by mutableStateOf(false)
    private lateinit var vm: EditorViewModel

    @Before fun setUp() {
        vm = EditorViewModel(ApplicationProvider.getApplicationContext<Application>())
        rule.setContent { SubDeckTheme { App(vm, imeVisible = ime) } }
    }

    private fun open(text: String = SAMPLE) {
        val uri = Uri.parse("content://test/ep01.ass")
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app.contentResolver).registerInputStreamSupplier(uri) { text.byteInputStream() }
        vm.openSubtitle(uri)
        awaitMain { vm.screen == Screen.EDITOR }
        rule.waitForIdle()
    }

    private fun shot(name: String) { rule.waitForIdle(); rule.onRoot().captureRoboImage("build/screens/$name.png") }

    @Test fun home() = shot("home")
    @Test fun editor() { open(); shot("editor") }
    @Test fun editorCollapsed() { open(); if (vm.timingExpanded) vm.toggleTiming(); shot("editor_collapsed") }
    @Test fun actors() { open(); vm.screen = Screen.ACTORS; shot("actors") }
    @Test fun distribution() { open(); vm.screen = Screen.DISTRIBUTION; shot("distribution") }
    @Test fun styles() { open(); vm.screen = Screen.STYLES; shot("styles") }
    @Test fun quickAssign() { open(); vm.startQuickAssign(QaScope.ALL); shot("quick_assign") }

    @Test fun stylesWithDuplicateNames() {
        open(SAMPLE.replace("Style: Sign,", "Style: Default,")); vm.screen = Screen.STYLES; rule.waitForIdle()
    }

    @Test fun editorTyping() { open(); ime = true; shot("editor_typing") }

    @Test fun messageStaysOnScreen() {
        open(); vm.message = "Проверка плашки"
        rule.waitForIdle()
        rule.onNodeWithText("Проверка плашки").assertIsDisplayed()
    }

    @Test fun swipeDeleteCanBeUndoneFromSnackbar() {
        open()
        val before = vm.doc.events
        rule.onNodeWithText("Посмотри, какая славная малышка.").performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(before.size - 1, vm.doc.events.size)
        rule.onNodeWithText("Вернуть").performClick()
        rule.waitForIdle()
        assertEquals(before, vm.doc.events)
    }

    @Test fun enterInTextInsertsAssLineBreak() {
        open()
        rule.onNode(hasSetTextAction() and hasText("Возьми себя в руки!")).performTextReplacement("Раз\nдва")
        rule.waitForIdle()
        assertEquals("Раз\\Nдва", vm.current!!.text)
    }

    @Test @Config(qualifiers = "w891dp-h411dp-xhdpi")
    fun editorLandscape() { open(); shot("editor_landscape") }

    companion object {
        val SAMPLE = """
            [Script Info]
            Title: Test
            ScriptType: v4.00+
            PlayResX: 1920
            PlayResY: 1080

            [V4+ Styles]
            Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
            Style: Default,Arial,64,&H00FFFFFF,&H000000FF,&H00000000,&H80000000,-1,0,0,0,100,100,0,0,1,3,1.5,2,40,40,40,204
            Style: Sign,Times New Roman,48,&H0000FFFF,&H000000FF,&H00000000,&H00000000,0,-1,0,0,100,100,0,0,1,2,0,8,10,10,10,1

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:07.79,0:00:09.34,Default,Иванов,0,0,0,,Возьми себя в руки!
            Dialogue: 0,0:00:09.42,0:00:11.88,Default,Милованова,0,0,0,,Посмотри, какая славная малышка.
            Dialogue: 0,0:00:12.47,0:00:15.59,Default,Иванов; Титов,0,0,0,,Если ты её бросишь,\Nчто с ней станет?
            Comment: 0,0:00:15.60,0:00:15.90,Default,,0,0,0,,заметка переводчика
            Dialogue: 0,0:00:15.68,0:00:16.35,Default,Бошс,0,0,0,,Останься с нами, пожалуйста, хотя бы ненадолго!
            Dialogue: 1,0:00:19.72,0:00:21.18,Sign,,0,0,0,,{\an8}Вывеска: деревня Ёдзакура
        """.trimIndent()
    }
}
