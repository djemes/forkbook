package app.forkbook.baselineprofile

import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.Until
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The paths opened most (NFR-3), as Forkcast's generator: cold start to the Library, scrolling it, a recipe, search,
 * the shopping list and Settings. Runs against the emulator's existing data (an app past first run); on a fresh install
 * it records the startup path only.
 */
@RunWith(AndroidJUnit4::class)
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    @Test
    fun generate() = rule.collect(packageName = PACKAGE, includeInStartupProfile = true) {
        pressHome()
        startActivityAndWait()
        if (!device.wait(Until.hasObject(By.desc(SETTINGS)), WAIT_MS)) return@collect

        // Scroll the Library down and back up, then open the first recipe and come back.
        device.findObject(By.scrollable(true))?.let { list ->
            list.fling(Direction.DOWN)
            device.waitForIdle()
            list.fling(Direction.UP)
            device.waitForIdle()
            list.children.firstOrNull { it.isClickable }?.let { recipe ->
                recipe.click()
                device.waitForIdle()
                Thread.sleep(SETTLE_MS)
                device.pressBack()
                device.wait(Until.hasObject(By.desc(SETTINGS)), WAIT_MS)
            }
        }

        // Search: type a word, then clear it.
        device.findObject(By.clazz("android.widget.EditText"))?.let { field ->
            field.click()
            field.text = "soup"
            device.waitForIdle()
            Thread.sleep(SETTLE_MS)
            device.pressBack() // keyboard
            device.pressBack() // search
            device.waitForIdle()
        }

        openAndReturn(SHOPPING)
        openAndReturn(SETTINGS)
    }

    private fun MacrobenchmarkScope.openAndReturn(description: String) {
        val button = device.findObject(By.desc(description)) ?: return
        button.click()
        device.waitForIdle()
        Thread.sleep(SETTLE_MS)
        device.pressBack()
        device.wait(Until.hasObject(By.desc(SETTINGS)), WAIT_MS)
    }

    private companion object {
        const val PACKAGE = "app.forkbook"
        const val SETTINGS = "Settings"
        const val SHOPPING = "Shopping list"
        const val WAIT_MS = 5_000L
        const val SETTLE_MS = 800L
    }
}
