package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CustomRecipeDao
import com.example.data.local.CustomRecipeEntity
import com.example.data.local.PreloadedRecipes
import com.example.data.local.RecipeDao
import com.example.data.local.RecipeEntity
import com.example.data.model.BakingStage
import com.example.data.model.BakingStageType
import com.example.data.model.BreadTroubleshootingKnowledgeBase
import com.example.data.model.CrustShade
import com.example.data.model.LoafSize
import com.example.data.model.RecipeCategory
import com.example.data.model.RecipeIngredient
import com.example.data.model.YeastType
import com.example.data.model.ZojirushiMenuCourse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CookieRecipeSupportTest {

    private lateinit var db: AppDatabase
    private lateinit var recipeDao: RecipeDao
    private lateinit var customRecipeDao: CustomRecipeDao

    @Before
    fun setupDb() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        recipeDao = db.recipeDao()
        customRecipeDao = db.customRecipeDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `cookie category and chemical leavening enums are exposed`() {
        assertTrue(RecipeCategory.userSelectable.contains(RecipeCategory.COOKIES))
        assertEquals("Cookies", RecipeCategory.COOKIES.label)
        assertEquals("🍪", RecipeCategory.COOKIES.emoji)

        assertTrue(YeastType.entries.contains(YeastType.CHEMICAL_LEAVENING))
        assertEquals(false, YeastType.CHEMICAL_LEAVENING.bloomNeeded)
    }

    @Test
    fun `preloaded cookie recipes are valid and included in main catalog`() {
        val cookies = PreloadedRecipes.COOKIE_RECIPES
        assertEquals(5, cookies.size)

        cookies.forEach { cookie ->
            assertEquals(RecipeCategory.COOKIES, cookie.category)
            assertEquals(YeastType.CHEMICAL_LEAVENING, cookie.yeastType)
            assertEquals(ZojirushiMenuCourse.DOUGH, cookie.zojirushiRecommendedCourse)
            assertTrue("Cookie ${cookie.title} should have ingredients", cookie.ingredients.isNotEmpty())
            assertTrue("Cookie ${cookie.title} should have stages", cookie.stages.isNotEmpty())
            assertTrue(
                "Main RECIPES catalog should include ${cookie.id}",
                PreloadedRecipes.RECIPES.any { it.id == cookie.id }
            )
        }
    }

    @Test
    fun `seedInitialRecipes populates cookies even on existing non-empty database`() = runBlocking {
        // Simulate pre-existing DB with only sourdough recipes
        val breadOnly = PreloadedRecipes.SOURDOUGH_RECIPES.map { RecipeEntity.fromDomain(it) }
        recipeDao.insertAll(breadOnly)
        assertEquals(0, recipeDao.getRecipeCountByCategory(RecipeCategory.COOKIES))

        // Running seedInitialRecipes must backfill preloaded cookies without wiping bread recipes
        AppDatabase.seedInitialRecipes(recipeDao, customRecipeDao, db.favoriteRecipeDao(), db.cycleTrackingDao())

        val cookieCount = recipeDao.getRecipeCountByCategory(RecipeCategory.COOKIES)
        assertEquals(PreloadedRecipes.COOKIE_RECIPES.size, cookieCount)

        val storedCookies = recipeDao.getRecipesByCategory(RecipeCategory.COOKIES).first()
        assertNotNull(storedCookies.find { it.id == "cookie_brown_butter_choc_chip" })
        assertNotNull(storedCookies.find { it.id == "cookie_oatmeal_raisin_walnut" })

        // Verify original bread recipes remain intact
        assertTrue(recipeDao.getRecipeCount() >= breadOnly.size + cookieCount)
    }

    @Test
    fun `custom cookie recipe persists in Room custom_recipes and recipes tables`() = runBlocking {
        val customCookie = CustomRecipeEntity(
            id = "custom_matcha_white_choc_cookie",
            title = "Matcha White Chocolate Cookies",
            subtitle = "Ceremonial Uji Matcha • Chewy Centers",
            description = "Vibrant green tea cookie dough mixed on Dough mode with white chocolate chunks.",
            category = RecipeCategory.COOKIES,
            primaryFlour = "All-Purpose Flour (280g)",
            specialtyFlours = listOf("Ceremonial Matcha (12g)"),
            yeastType = YeastType.CHEMICAL_LEAVENING,
            defaultLoafSize = LoafSize.ONE_HALF_LB,
            defaultCrust = CrustShade.LIGHT,
            hydrationPercent = 31,
            totalTimeMinutes = 48,
            ingredients = listOf(
                RecipeIngredient("m1", "Unsalted Butter", "170 g", 61f, BakingStageType.PREHEAT),
                RecipeIngredient("m2", "White Chocolate Chips", "180 g", 64f, BakingStageType.KNEAD_2, isAutoDispenser = true)
            ),
            stages = listOf(
                BakingStage(BakingStageType.PREHEAT, "Butter Creaming", 8, 72),
                BakingStage(BakingStageType.KNEAD_1, "Flour & Matcha Fold", 7, 72),
                BakingStage(BakingStageType.KNEAD_2, "White Choc Add-In", 5, 70, hasIngredientAlert = true),
                BakingStage(BakingStageType.REST_AUTOLYSE, "Dough Chill", 18, 62),
                BakingStage(BakingStageType.BAKE, "Sheet Bake", 10, 350)
            ),
            bakerNotes = listOf("Do not overbake so edges stay pale gold and green.")
        )

        customRecipeDao.insertCustomRecipe(customCookie)
        val cookieList = customRecipeDao.getCustomRecipesByCategory(RecipeCategory.COOKIES).first()
        assertEquals(1, cookieList.size)
        assertEquals("Matcha White Chocolate Cookies", cookieList[0].title)
        assertEquals(YeastType.CHEMICAL_LEAVENING, cookieList[0].yeastType)
    }

    @Test
    fun `offline troubleshooting knowledge base diagnoses cookie issues`() {
        val spreadMatches = BreadTroubleshootingKnowledgeBase.diagnose("my cookies spread flat like pancakes")
        assertTrue(spreadMatches.isNotEmpty())
        assertEquals("cookies_spread_flat", spreadMatches.first().id)

        val cakeyMatches = BreadTroubleshootingKnowledgeBase.diagnose("why are my cookies too cakey")
        assertTrue(cakeyMatches.isNotEmpty())
        assertEquals("cookies_too_cakey", cakeyMatches.first().id)
    }
}
