package com.example

import com.example.data.local.PreloadedRecipes
import com.example.data.model.TemporaryShoppingListStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemporaryShoppingListTest {

    @Test
    fun `generating list from selected recipe ingredients avoids duplicates and tracks source`() {
        val store = TemporaryShoppingListStore()
        val cookieRecipe = PreloadedRecipes.COOKIE_RECIPES.first()
        val chosen = cookieRecipe.ingredients.take(3)

        val addedCount = store.addIngredientsFromRecipe(cookieRecipe, chosen)
        assertEquals(3, addedCount)
        assertEquals(3, store.items.value.size)

        store.items.value.forEach { item ->
            assertEquals(cookieRecipe.id, item.sourceRecipeId)
            assertEquals(cookieRecipe.title, item.sourceRecipeTitle)
            assertFalse(item.isChecked)
        }

        // Re-adding overlapping selection should update cleanly without creating duplicate rows
        val secondSelection = cookieRecipe.ingredients.take(4)
        store.addIngredientsFromRecipe(cookieRecipe, secondSelection)
        assertEquals(4, store.items.value.size)
    }

    @Test
    fun `adding ingredients from multiple recipes keeps distinct recipe sources`() {
        val store = TemporaryShoppingListStore()
        val sourdough = PreloadedRecipes.SOURDOUGH_RECIPES.first()
        val cookie = PreloadedRecipes.COOKIE_RECIPES.first()

        store.addIngredientsFromRecipe(sourdough, sourdough.ingredients.take(2))
        store.addIngredientsFromRecipe(cookie, cookie.ingredients.take(2))

        assertEquals(4, store.items.value.size)
        assertEquals(2, store.items.value.count { it.sourceRecipeId == sourdough.id })
        assertEquals(2, store.items.value.count { it.sourceRecipeId == cookie.id })
    }

    @Test
    fun `manage custom items, check off, edit, remove, and clear operations`() {
        val store = TemporaryShoppingListStore()
        val cookie = PreloadedRecipes.COOKIE_RECIPES.first()
        store.addIngredientsFromRecipe(cookie, cookie.ingredients.take(2))

        // Blank item rejected
        assertFalse(store.addCustomItem("   ", "1 bag"))
        // Valid custom item added
        assertTrue(store.addCustomItem("Parchment Paper", ""))
        assertEquals(3, store.items.value.size)

        val customItem = store.items.value.last()
        assertEquals("Parchment Paper", customItem.name)
        assertEquals("1x", customItem.amount)

        // Edit item
        store.updateItem(customItem.id, "Unbleached Parchment Sheets", "2 packs")
        val updatedCustom = store.items.value.find { it.id == customItem.id }!!
        assertEquals("Unbleached Parchment Sheets", updatedCustom.name)
        assertEquals("2 packs", updatedCustom.amount)

        // Toggle single item checked & clear checked
        val firstId = store.items.value.first().id
        store.toggleItemChecked(firstId)
        assertTrue(store.items.value.first { it.id == firstId }.isChecked)
        store.clearChecked()
        assertEquals(2, store.items.value.size)
        assertFalse(store.items.value.any { it.id == firstId })

        // Check all & verify
        store.setAllChecked(true)
        assertTrue(store.items.value.all { it.isChecked })

        // Remove single item
        store.removeItem(customItem.id)
        assertEquals(1, store.items.value.size)

        // Clear all
        store.clearAll()
        assertTrue(store.items.value.isEmpty())
    }

    @Test
    fun `plain text export formats checked and unchecked items`() {
        val store = TemporaryShoppingListStore()
        val cookie = PreloadedRecipes.COOKIE_RECIPES.first()
        store.addIngredientsFromRecipe(cookie, cookie.ingredients.take(1))
        store.addCustomItem("Flaky Sea Salt", "1 tin")

        val firstId = store.items.value.first().id
        store.toggleItemChecked(firstId)

        val exported = store.formatAsPlainText()
        assertTrue(exported.contains("CrustCraft Temporary Shopping List"))
        assertTrue(exported.contains("[x]"))
        assertTrue(exported.contains("[ ] Flaky Sea Salt — 1 tin"))
    }
}
