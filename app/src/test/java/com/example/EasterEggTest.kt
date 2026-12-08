package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.eastereggs.BakerEasterEgg
import com.example.data.eastereggs.EasterEggManager
import com.example.data.eastereggs.EasterEggSecrets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class EasterEggTest {

    @Test
    fun testUnlockingAndPersistingEasterEggs() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = EasterEggManager(context)

        assertEquals(0, manager.state.value.discoveredCount)
        assertEquals(6, manager.state.value.totalCount)

        val newlyUnlocked = manager.unlock(BakerEasterEgg.GOLDEN_CRUMB_TAPS)
        assertTrue(newlyUnlocked)
        assertEquals(1, manager.state.value.discoveredCount)
        assertTrue(manager.state.value.goldenCrumbModeEnabled)
        assertEquals(BakerEasterEgg.GOLDEN_CRUMB_TAPS, manager.state.value.recentlyUnlocked)

        // Second unlock of same egg should return false and keep count at 1
        assertFalse(manager.unlock(BakerEasterEgg.GOLDEN_CRUMB_TAPS))
        assertEquals(1, manager.state.value.discoveredCount)

        // Verify persistence across new manager instance
        val reloadedManager = EasterEggManager(context)
        assertEquals(1, reloadedManager.state.value.discoveredCount)
        assertTrue(reloadedManager.state.value.goldenCrumbModeEnabled)
    }

    @Test
    fun testOfflineChatSecretCommands() {
        val sudoMatch = EasterEggSecrets.matchChatSecret("sudo make me bread")
        assertNotNull(sudoMatch)
        assertTrue(sudoMatch!!.first.contains("115 RPM"))
        assertTrue(sudoMatch.second)

        val jokeMatch = EasterEggSecrets.matchChatSecret("tell me a bread joke")
        assertNotNull(jokeMatch)
        assertTrue(jokeMatch!!.second)

        val haikuMatch = EasterEggSecrets.matchChatSecret("write a sourdough haiku")
        assertNotNull(haikuMatch)
        assertTrue(haikuMatch!!.first.contains("Haiku"))

        val normalQuery = EasterEggSecrets.matchChatSecret("Why did my loaf top collapse?")
        assertNull(normalQuery)
    }

    @Test
    fun testSecretGoldRushRecipeIntegrity() {
        val recipe = EasterEggSecrets.SECRET_GOLD_RUSH_RECIPE
        assertEquals("secret_1849_gold_rush_sourdough", recipe.id)
        assertEquals(72, recipe.hydrationPercent)
        assertTrue(recipe.stages.any { it.hasIngredientAlert })
        assertTrue(recipe.ingredients.any { it.name.contains("Golden Raisins", ignoreCase = true) })
    }

    @Test
    fun testFortuneCookieCyclesThroughFortunes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = EasterEggManager(context)

        val first = manager.state.value.currentFortune
        manager.nextFortune()
        val second = manager.state.value.currentFortune
        assertTrue(first != second)
    }
}
