package com.example.data.eastereggs

import android.content.Context
import com.example.data.model.BakingStage
import com.example.data.model.BakingStageType
import com.example.data.model.BreadRecipe
import com.example.data.model.CrustShade
import com.example.data.model.LoafSize
import com.example.data.model.RecipeCategory
import com.example.data.model.RecipeIngredient
import com.example.data.model.YeastType
import com.example.data.model.ZojirushiMenuCourse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class BakerEasterEgg(
    val id: String,
    val title: String,
    val badgeEmoji: String,
    val unlockMessage: String,
    val crypticHint: String,
    val flavorQuote: String
) {
    GOLDEN_CRUMB_TAPS(
        id = "egg_golden_crumb_taps",
        title = "Sourdough Whisperer",
        badgeEmoji = "👑",
        unlockMessage = "You tapped the Baker's title 7 times! Golden Crumb Mode & the Secret Vault are yours!",
        crypticHint = "Android developers tap build numbers... true bakers tap the title at the very top of the oven.",
        flavorQuote = "With great gluten comes great oven spring."
    ),
    HYDRATION_ALCHEMIST(
        id = "egg_hydration_alchemist",
        title = "Hydration Alchemist",
        badgeEmoji = "🥣",
        unlockMessage = "100%+ hydration?! You've officially discovered Artisan Bread Soup (or legendary Pan de Cristal)!",
        crypticHint = "Push the Hydration Calculator until your dough becomes a swimming pool — or find the Answer to the Universe (42%).",
        flavorQuote = "At 105% hydration, you don't knead the dough. You politely negotiate with a puddle."
    ),
    VAULT_MOTHERDOUGH(
        id = "egg_vault_motherdough",
        title = "Keeper of the 1849 Motherdough",
        badgeEmoji = "📜",
        unlockMessage = "You whispered the forbidden keyword into the Recipe Library and unearthed the 1849 Gold Rush Sourdough!",
        crypticHint = "Search the Recipe Library for a 'secret', 'motherdough', 'golden loaf', or even a 'cake'...",
        flavorQuote = "Legend says this starter survived three wagons, two winters, and one very curious bear."
    ),
    LID_PEEK_GREMLIN(
        id = "egg_lid_peek_gremlin",
        title = "The Lid-Peek Gremlin",
        badgeEmoji = "👀",
        unlockMessage = "5 lid peeks in a row! Stop lifting the lid or your loaf dome will faint from stage fright!",
        crypticHint = "Every bread maker manual warns you not to repeatedly open the inspection lid on the Dashboard...",
        flavorQuote = "A watched boule never crowns."
    ),
    YEAST_WHISPERER_CHAT(
        id = "egg_yeast_whisperer_chat",
        title = "Comedian of the Crumb",
        badgeEmoji = "🎤",
        unlockMessage = "You unlocked the Loaf Doctor's secret offline command! Fresh puns & sourdough haikus on tap.",
        crypticHint = "Ask the AI Loaf Doctor for a 'bread joke', a 'sourdough haiku', or try 'sudo make me bread'.",
        flavorQuote = "I knead you to know how much you loaf this app."
    ),
    FIRMWARE_KNEADER(
        id = "egg_firmware_kneader",
        title = "Secret Firmware Kneader",
        badgeEmoji = "⚙️",
        unlockMessage = "You tapped the Artisan Firmware footer in Settings 5 times and cracked open the Crumb Vault!",
        crypticHint = "Scroll all the way to the very bottom of Machine Settings and inspect the firmware build tag closely.",
        flavorQuote = "Built with 100% organic coroutines and zero artificial preservatives."
    )
}

data class EasterEggUiState(
    val discoveredIds: Set<String> = emptySet(),
    val goldenCrumbModeEnabled: Boolean = false,
    val confettiBurstId: Long = 0L,
    val recentlyUnlocked: BakerEasterEgg? = null,
    val showVaultDialog: Boolean = false,
    val currentFortune: String = EasterEggSecrets.BAKER_FORTUNES.first()
) {
    val discoveredCount: Int get() = discoveredIds.size
    val totalCount: Int get() = BakerEasterEgg.entries.size
    val allDiscovered: Boolean get() = discoveredCount == totalCount
}

object EasterEggSecrets {

    val BAKER_FORTUNES = listOf(
        "A patient bulk ferment solves 80% of life's problems.",
        "Trust the windowpane test, not the clock.",
        "Remove the kneading paddle before the final proof — your future self will thank you.",
        "If your loaf collapses, slice it thick and call it 'Rustic French Toast Foundation'.",
        "Wild yeast moves on its own schedule. You merely pay the rent.",
        "Too much salt slows the yeast; too little salt steals the soul of the crust.",
        "A blistered mahogany crust is nature's applause.",
        "Always weigh your flour in grams — a scoop is a guess, a scale is science.",
        "Never slice a hot loaf... unless you accept the glorious consequences of steamy butter.",
        "High hydration teaches humility, slap-and-folds, and very clean fingernails.",
        "Even a dense brick loaf makes legendary garlic croutons.",
        "Warm water wakes the yeast; scalding water sends it to bread Valhalla.",
        "The best bread machine cycle is the one that fills your house with aroma at 7 AM.",
        "Cold retardation in the fridge turns humble flour into complex flavor fireworks.",
        "When in doubt, add toasted walnuts and golden raisins at the Knead 2 chime."
    )

    val BAKER_JOKES = listOf(
        "🥖 Why did the sourdough starter break up with the baguette?\n\nIt felt taken for granary, and the relationship had gone completely stale!",
        "🍞 What did the bread machine say when the baker forgot the salt?\n\n\"Honestly, this whole cycle feels a little bland — I'm rising above it.\"",
        "🥐 Why are bakers always so calm under pressure?\n\nBecause no matter how heated things get, they always know how to loaf around and let it rest.",
        "🌾 What's a loaf of bread's favorite music genre?\n\nRye-thm and Blues — though sourdough prefers slow fermentation jazz!",
        "🔥 Why did the brioche get promoted at the bakery?\n\nBecause it really knew how to bring home the butter and never crumbled under heat!"
    )

    val BAKER_HAIKUS = listOf(
        "🌾 Sourdough Haiku:\n\nWarm flour drinks the rain,\nWild bubbles wake in silence,\nGolden crust sings crisp.",
        "🍞 Bread Machine Haiku:\n\nTwin blades spin at dawn,\nChime rings out for sweet raisins,\nHome smells like pure gold.",
        "🔥 Oven Spring Haiku:\n\nRazor draws a smile,\nSteam lifts high the blistered ear,\nButter melts like snow."
    )

    fun matchChatSecret(input: String): Pair<String, Boolean>? {
        val lower = input.lowercase().trim()
        return when {
            lower.contains("sudo make me bread") || lower.contains("sudo make me a sandwich") || lower.contains("sudo bake") -> {
                "⚡ `sudo` privileges verified! Bypassing standard preheat...\n\n" +
                    "• Firing twin kneading blades to **115 RPM**\n" +
                    "• Dialing radiant lid heater to **385°F Artisan Golden**\n" +
                    "• Deploying emergency toasted walnuts & raisins\n\n" +
                    "One legendary loaf coming right up, Master Baker! 👑🥖\n\n" +
                    "*(🥚 Secret Easter Egg Discovered: Comedian of the Crumb!)*" to true
            }
            lower.contains("bread joke") || lower.contains("yeast joke") || lower.contains("baking pun") || lower == "pun" || lower == "joke" -> {
                val joke = BAKER_JOKES[(System.currentTimeMillis() / 1000).toInt().mod(BAKER_JOKES.size)]
                "$joke\n\n*(Ask again for another joke, or try \"sourdough haiku\"! 🥚 Secret unlocked!)*" to true
            }
            lower.contains("haiku") || lower.contains("bread poem") || lower.contains("sourdough poem") -> {
                val haiku = BAKER_HAIKUS[(System.currentTimeMillis() / 1000).toInt().mod(BAKER_HAIKUS.size)]
                "$haiku\n\n*(🥚 Secret Easter Egg Discovered: Comedian of the Crumb!)*" to true
            }
            lower.contains("who is the best baker") || lower.contains("best baker") -> {
                "🏆 Scanning global crumb telemetry...\n\n" +
                    "Result: **YOU!** Anyone who troubleshoots hydration percentages, listens for the Knead 2 raisin chime, and respects the poke test is officially Hall-of-Fame Baker material. 👑🍞\n\n" +
                    "*(🥚 Secret Easter Egg Discovered: Comedian of the Crumb!)*" to true
            }
            lower == "easter egg" || lower == "easter eggs" || lower.contains("secret code") -> {
                "🥚 **Psst... Master Baker's Secret Whisper:**\n\n" +
                    "There are **6 hidden Easter Eggs** baked into CrustCraft! Try:\n" +
                    "1. Tapping the top bar title 7 times 👑\n" +
                    "2. Pushing the Hydration Calculator to 100%+ or 42% 🥣\n" +
                    "3. Searching `motherdough` or `secret` in the Recipe Library 📜\n" +
                    "4. Opening the dashboard lid 5 times 👀\n" +
                    "5. Tapping the Firmware footer in Settings 5 times ⚙️\n" +
                    "6. Asking me for a `bread joke`, `haiku`, or `sudo make me bread` 🎤" to true
            }
            else -> null
        }
    }

    /**
     * Secret unlockable recipe saved to Room when the user discovers the Recipe Library search egg!
     */
    val SECRET_GOLD_RUSH_RECIPE = BreadRecipe(
        id = "secret_1849_gold_rush_sourdough",
        title = "1849 Gold Rush Motherdough",
        subtitle = "Secret Vault Recipe • Honey-Oat & Golden Raisin Sourdough",
        description = "An unlocked secret heirloom loaf inspired by 1849 California prospector camp sourdoughs—enriched with wildflower honey, toasted rolled oats, golden raisins, and cracked walnuts for a gleaming amber crust.",
        category = RecipeCategory.SOURDOUGH,
        primaryFlour = "High-Protein Artisan Bread Flour",
        specialtyFlours = listOf("Stone-Ground Whole Wheat", "Toasted Rolled Oats"),
        yeastType = YeastType.SOURDOUGH_STARTER,
        defaultLoafSize = LoafSize.TWO_LB,
        defaultCrust = CrustShade.ARTISAN_CRISPY,
        hydrationPercent = 72,
        totalTimeMinutes = 250,
        ingredients = listOf(
            RecipeIngredient("gr_1", "Warm Spring Water (82°F)", "270 ml", 60.0f, BakingStageType.PREHEAT),
            RecipeIngredient("gr_2", "Active 1849 Wild Levain (100% hydr.)", "120 g", 26.7f, BakingStageType.PREHEAT),
            RecipeIngredient("gr_3", "Wildflower Honey", "35 g", 7.8f, BakingStageType.PREHEAT),
            RecipeIngredient("gr_4", "Unsalted Cultured Butter", "30 g", 6.7f, BakingStageType.KNEAD_1),
            RecipeIngredient("gr_5", "Artisan Bread Flour", "380 g", 84.4f, BakingStageType.PREHEAT),
            RecipeIngredient("gr_6", "Stone-Ground Whole Wheat Flour", "70 g", 15.6f, BakingStageType.PREHEAT),
            RecipeIngredient("gr_7", "Fine Sea Salt", "9 g", 2.0f, BakingStageType.KNEAD_1),
            RecipeIngredient("gr_8", "Golden Raisins (Add-In Chime)", "75 g", 16.7f, BakingStageType.KNEAD_2, isAutoDispenser = true),
            RecipeIngredient("gr_9", "Toasted Walnuts (Add-In Chime)", "50 g", 11.1f, BakingStageType.KNEAD_2, isAutoDispenser = true)
        ),
        stages = listOf(
            BakingStage(BakingStageType.PREHEAT, "Prospector Warm Temper", 20, 82, 12, 0),
            BakingStage(BakingStageType.KNEAD_1, "Honey-Butter Incorporation", 12, 82, 0, 50),
            BakingStage(BakingStageType.REST_AUTOLYSE, "Gold Rush Autolyse Rest", 15, 82, 0, 0),
            BakingStage(
                BakingStageType.KNEAD_2,
                "Twin-Blade Golden Knead",
                20,
                84,
                0,
                115,
                hasIngredientAlert = true,
                alertTitle = "Secret Chime: Add Golden Raisins & Walnuts",
                alertDescription = "Drop your golden raisins and toasted walnuts at the 15-minute mark!"
            ),
            BakingStage(BakingStageType.RISE_1, "Wild Yeast Bulk Ferment", 55, 85, 20, 0),
            BakingStage(
                BakingStageType.PUNCH_DOWN,
                "Extract Blades & Shape",
                3,
                85,
                0,
                30,
                hasIngredientAlert = true,
                alertTitle = "Remove Twin Paddles",
                alertDescription = "Lift paddles gently for an unbroken heirloom crumb."
            ),
            BakingStage(BakingStageType.RISE_2, "Creek-Side Intermediate Proof", 35, 86, 25, 0),
            BakingStage(BakingStageType.RISE_3, "Final Crown Rise", 35, 90, 30, 0),
            BakingStage(BakingStageType.BAKE, "Mahogany Hearth Bake", 45, 385, 95, 0),
            BakingStage(BakingStageType.KEEP_WARM, "Golden Crust Vent", 10, 140, 10, 0)
        ),
        bakerNotes = listOf(
            "Unlocked from the CrustCraft Forbidden Crumb Vault!",
            "Plump golden raisins in warm tea for 10 minutes and pat completely dry before the Knead 2 chime.",
            "Brush the crown with a whisper of honey-butter during the final 3 minutes of baking for a gleaming nugget finish."
        ),
        isCustom = true,
        zojirushiRecommendedCourse = ZojirushiMenuCourse.EUROPEAN,
        isFavorite = true
    )
}

/**
 * Lightweight, persistent Easter Egg discovery tracker backed by SharedPreferences.
 */
class EasterEggManager(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        EasterEggUiState(
            discoveredIds = prefs.getStringSet(KEY_DISCOVERED, emptySet())?.toSet() ?: emptySet(),
            goldenCrumbModeEnabled = prefs.getBoolean(KEY_GOLDEN_MODE, false),
            currentFortune = EasterEggSecrets.BAKER_FORTUNES.first()
        )
    )
    val state: StateFlow<EasterEggUiState> = _state.asStateFlow()

    fun unlock(egg: BakerEasterEgg, triggerConfetti: Boolean = true): Boolean {
        val currentIds = _state.value.discoveredIds
        val isNew = egg.id !in currentIds
        val updatedIds = currentIds + egg.id

        prefs.edit()
            .putStringSet(KEY_DISCOVERED, updatedIds)
            .apply()

        _state.update { current ->
            current.copy(
                discoveredIds = updatedIds,
                recentlyUnlocked = egg,
                confettiBurstId = if (triggerConfetti) System.currentTimeMillis() else current.confettiBurstId,
                goldenCrumbModeEnabled = if (egg == BakerEasterEgg.GOLDEN_CRUMB_TAPS) true else current.goldenCrumbModeEnabled
            )
        }

        if (egg == BakerEasterEgg.GOLDEN_CRUMB_TAPS) {
            prefs.edit().putBoolean(KEY_GOLDEN_MODE, true).apply()
        }
        return isNew
    }

    fun dismissRecentlyUnlocked() {
        _state.update { it.copy(recentlyUnlocked = null) }
    }

    fun openVault() {
        _state.update { it.copy(showVaultDialog = true, recentlyUnlocked = null) }
    }

    fun closeVault() {
        _state.update { it.copy(showVaultDialog = false) }
    }

    fun toggleGoldenCrumbMode(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_GOLDEN_MODE, enabled).apply()
        _state.update { it.copy(goldenCrumbModeEnabled = enabled) }
    }

    fun triggerBreadRain() {
        _state.update { it.copy(confettiBurstId = System.currentTimeMillis()) }
    }

    fun nextFortune() {
        val list = EasterEggSecrets.BAKER_FORTUNES
        val currentIndex = list.indexOf(_state.value.currentFortune)
        val nextIndex = (currentIndex + 1) % list.size
        _state.update { it.copy(currentFortune = list[nextIndex]) }
    }

    companion object {
        private const val PREFS_NAME = "crustcraft_easter_eggs"
        private const val KEY_DISCOVERED = "discovered_eggs"
        private const val KEY_GOLDEN_MODE = "golden_crumb_mode"

        @Volatile
        private var INSTANCE: EasterEggManager? = null

        fun getInstance(context: Context): EasterEggManager {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: EasterEggManager(context.applicationContext).also { INSTANCE = it }
            }
        }
    }
}
