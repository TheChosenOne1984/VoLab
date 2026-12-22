package de.volab.app.ui

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import dagger.hilt.android.testing.HiltAndroidRule
import de.volab.app.MainActivity
import de.volab.app.data.repo.DataWiper
import javax.inject.Inject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule

/**
 * Starts every test from a clean device state (settings, secrets and PIN wiped),
 * lets the test seed data, then launches the activity.
 */
abstract class UiTestBase {
    @get:Rule(order = 0)
    val hilt = HiltAndroidRule(this)

    @get:Rule(order = 1)
    val compose = createEmptyComposeRule()

    @Inject lateinit var wiper: DataWiper

    private var scenario: ActivityScenario<MainActivity>? = null

    protected val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    protected fun str(@StringRes id: Int, vararg args: Any): String = context.getString(id, *args)

    protected fun plural(@PluralsRes id: Int, n: Int): String = context.resources.getQuantityString(id, n, n)

    @Before
    fun baseSetUp() {
        hilt.inject()
        runBlocking { wiper.wipeEverything() }
        de.volab.app.FakeVoice.reset()
        de.volab.app.FakeOnDeviceAi.reset()
    }

    @After
    fun baseTearDown() {
        scenario?.close()
        runBlocking { wiper.wipeEverything() }
    }

    protected fun launch() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        compose.waitForIdle()
    }

    /** True if any view of the activity asks to keep the display on. */
    protected fun screenKeptOn(): Boolean {
        compose.waitForIdle()
        var on = false
        scenario!!.onActivity { activity ->
            fun walk(v: android.view.View) {
                if (v.keepScreenOn) on = true
                if (v is android.view.ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
            }
            walk(activity.window.decorView)
        }
        return on
    }

    protected fun clickText(text: String) {
        compose.waitUntilExists(text)
        // Large font sizes push buttons below the fold: scroll there first (if inside a scrollable).
        runCatching { compose.onNodeWithText(text).performScrollTo() }
        compose.onNodeWithText(text).performClick()
    }

    protected fun enterPin(pin: String) {
        pin.forEach { clickText(it.toString()) }
    }

    /** True once the grown-up check without PIN is on screen. */
    protected fun grownUpCheckShown(): Boolean = compose.onAllNodesWithTag("hurdle_answer").fetchSemanticsNodes().isNotEmpty()

    /** Answers the grown-up check without PIN (tests always get [de.volab.app.TestHurdle.NUMBER]). */
    protected fun passGrownUpCheck(answer: Int = de.volab.app.TestHurdle.NUMBER) {
        compose.waitUntil(5_000) { grownUpCheckShown() }
        compose.onNodeWithTag("hurdle_answer").performTextReplacement(answer.toString())
        compose.onNodeWithTag("hurdle_ok").performClick()
        compose.waitForIdle()
    }
}
