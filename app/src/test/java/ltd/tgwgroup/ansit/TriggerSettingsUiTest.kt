package ltd.tgwgroup.ansit

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "zh-rCN-w393dp-h900dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TriggerSettingsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun exactNumericThresholdCanBeSavedWhileServiceIsStopped() {
        val state = mutableStateOf(MainState(triggerLoading = false))
        var saved = ""
        compose.setContent { AnsItTheme { AnsItContent(state.value,
            onTriggerEdit = { state.value = state.value.copy(triggerText = it, triggerDirty = true) },
            onTriggerSave = { saved = state.value.triggerText }) } }
        compose.onNodeWithTag("trigger_millis").performScrollTo().performTextReplacement("925")
        compose.onNodeWithTag("save_trigger").performScrollTo().assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals("925", saved); assertEquals(650, state.value.triggerHoldMillis) }
        render("trigger-settings")
    }
    @Test fun invalidThresholdCannotBeSaved() {
        val state = mutableStateOf(MainState(triggerLoading = false))
        compose.setContent { AnsItTheme { AnsItContent(state.value, onTriggerEdit = {
            state.value = state.value.copy(triggerText = it) }) } }
        for (value in listOf("50", "3001", "abc", "")) {
            compose.onNodeWithTag("trigger_millis").performScrollTo().performTextReplacement(value)
            compose.onNodeWithTag("save_trigger").performScrollTo().assertIsNotEnabled()
        }
    }
    @Test fun sliderAndRestoreDefaultOnlyEditDraftUntilSaved() {
        val state = mutableStateOf(MainState(triggerLoading = false))
        var saves = 0
        compose.setContent { AnsItTheme { AnsItContent(state.value,
            onTriggerEdit = { state.value = state.value.copy(triggerText = it, triggerDirty = true) },
            onTriggerSave = { saves++ }) } }
        compose.onNodeWithTag("trigger_slider").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(1200f) }
        compose.onNodeWithTag("trigger_millis").assertTextContains("1200")
        compose.onNodeWithTag("reset_trigger").performScrollTo().performClick()
        compose.onNodeWithTag("trigger_millis").assertTextContains("650")
        compose.runOnIdle { assertEquals(0, saves) }
        compose.onNodeWithTag("save_trigger").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(1, saves) }
    }
    @Test fun swapSwitchOnlyEditsDraftUntilSaved() {
        val state = mutableStateOf(MainState(triggerLoading = false))
        var savedSwap = false
        compose.setContent { AnsItTheme { AnsItContent(state.value,
            onTriggerSwap = { state.value = state.value.copy(triggerSwap = it, triggerDirty = true) },
            onTriggerSave = { savedSwap = state.value.triggerSwap }) } }
        compose.onNodeWithTag("swap_taps").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, state.value.triggerSwap) }
        compose.onNodeWithTag("save_trigger").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, savedSwap) }
        render("trigger-swap")
    }

    /** The on-screen gesture help must follow the saved swap setting, not a fixed description. */
    @Test fun gestureHelpFollowsTheSavedSwapSetting() {
        val running = RootServiceStarter.Snapshot(RootServiceStarter.State.RUNNING, "", "", RootServiceStarter.Hook.LOADED, "", "")
        compose.setContent { AnsItTheme { AnsItContent(MainState(triggerLoading = false, hookCurrent = true,
            root = RootAccess.GRANTED, snapshot = running, triggerSavedSwap = false)) } }
        compose.onNodeWithText("双击电池：下一题（保留上下文）；三击电池：下一题（不保留上下文）", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("双击保留上下文，三击清空上下文", substring = true).performScrollTo().assertIsDisplayed()
    }

    @Test fun swappedGestureHelpDescribesTheInvertedMapping() {
        val running = RootServiceStarter.Snapshot(RootServiceStarter.State.RUNNING, "", "", RootServiceStarter.Hook.LOADED, "", "")
        compose.setContent { AnsItTheme { AnsItContent(MainState(triggerLoading = false, hookCurrent = true,
            root = RootAccess.GRANTED, snapshot = running, triggerSavedSwap = true)) } }
        compose.onNodeWithText("双击电池：下一题（不保留上下文）；三击电池：下一题（保留上下文）", substring = true)
            .performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("双击清空上下文，三击保留上下文", substring = true).performScrollTo().assertIsDisplayed()
    }

    /** A single tap pages the answer, so the help must not still promise collapse/expand. */
    @Test fun singleTapHelpDescribesPagingRatherThanCollapsing() {
        val running = RootServiceStarter.Snapshot(RootServiceStarter.State.RUNNING, "", "", RootServiceStarter.Hook.LOADED, "", "")
        compose.setContent { AnsItTheme { AnsItContent(MainState(triggerLoading = false, hookCurrent = true,
            root = RootAccess.GRANTED, snapshot = running, triggerSavedSwap = false)) } }
        compose.onNodeWithText("单击电池：答案翻到下一页，底部显示页码（如 1/10），看完最后一页再单击回到第一页",
            substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("单击收起", substring = true).assertDoesNotExist()
    }
    private fun render(name: String) {
        val directory = System.getProperty("ansit.renderDir") ?: return
        compose.runOnIdle {
            val view = compose.activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val file = File(directory, name + ".png"); file.parentFile?.mkdirs()
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
        }
    }
}
