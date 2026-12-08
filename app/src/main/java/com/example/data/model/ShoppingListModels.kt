package com.example.data.model

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.UUID

/**
 * Represents a single item in the user's temporary in-session shopping list.
 * Kept strictly in memory for the current app session as a temporary grocery checklist.
 */
data class ShoppingListItem(
    val id: String,
    val name: String,
    val amount: String,
    val sourceRecipeId: String? = null,
    val sourceRecipeTitle: String? = null,
    val isChecked: Boolean = false,
    val addedAtMillis: Long = System.currentTimeMillis()
)

/**
 * In-memory manager for the temporary shopping list.
 * Supports generating items from selected recipe ingredients, adding custom items,
 * checking off purchased items, adjusting quantities, clearing checked/all items,
 * and exporting as a plain-text checklist.
 */
class TemporaryShoppingListStore {
    private val _items = MutableStateFlow<List<ShoppingListItem>>(emptyList())
    val items: StateFlow<List<ShoppingListItem>> = _items.asStateFlow()

    /**
     * Adds selected ingredients from a recipe to the temporary shopping list.
     * Avoids duplicating the exact same recipe+ingredient pair; updates amount/resets check if re-added.
     * Returns the number of ingredients processed.
     */
    fun addIngredientsFromRecipe(
        recipe: BreadRecipe,
        selectedIngredients: List<RecipeIngredient>
    ): Int {
        if (selectedIngredients.isEmpty()) return 0

        _items.update { current ->
            val mutable = current.toMutableList()
            selectedIngredients.forEach { ingredient ->
                val deterministicId = "recipe_${recipe.id}_${ingredient.id}"
                val existingIndex = mutable.indexOfFirst { it.id == deterministicId }
                val newItem = ShoppingListItem(
                    id = deterministicId,
                    name = ingredient.name.trim(),
                    amount = ingredient.amount.trim(),
                    sourceRecipeId = recipe.id,
                    sourceRecipeTitle = recipe.title,
                    isChecked = false
                )
                if (existingIndex >= 0) {
                    mutable[existingIndex] = newItem
                } else {
                    mutable.add(newItem)
                }
            }
            mutable
        }
        return selectedIngredients.size
    }

    /**
     * Adds a manual custom grocery item to the temporary shopping list.
     */
    fun addCustomItem(name: String, amount: String = ""): Boolean {
        val cleanName = name.trim()
        if (cleanName.isEmpty()) return false
        val cleanAmount = amount.trim().ifEmpty { "1x" }

        _items.update { current ->
            current + ShoppingListItem(
                id = "custom_shop_${UUID.randomUUID()}",
                name = cleanName,
                amount = cleanAmount,
                sourceRecipeId = null,
                sourceRecipeTitle = null,
                isChecked = false
            )
        }
        return true
    }

    fun toggleItemChecked(itemId: String) {
        _items.update { current ->
            current.map { item ->
                if (item.id == itemId) item.copy(isChecked = !item.isChecked) else item
            }
        }
    }

    fun updateItem(itemId: String, newName: String, newAmount: String) {
        val cleanName = newName.trim()
        val cleanAmount = newAmount.trim()
        if (cleanName.isEmpty()) return

        _items.update { current ->
            current.map { item ->
                if (item.id == itemId) {
                    item.copy(
                        name = cleanName,
                        amount = cleanAmount.ifEmpty { item.amount }
                    )
                } else {
                    item
                }
            }
        }
    }

    fun removeItem(itemId: String) {
        _items.update { current -> current.filterNot { it.id == itemId } }
    }

    fun setAllChecked(checked: Boolean) {
        _items.update { current ->
            current.map { it.copy(isChecked = checked) }
        }
    }

    fun clearChecked() {
        _items.update { current -> current.filterNot { it.isChecked } }
    }

    fun clearAll() {
        _items.value = emptyList()
    }

    fun formatAsPlainText(): String {
        val list = _items.value
        if (list.isEmpty()) return ""
        val sb = StringBuilder("CrustCraft Temporary Shopping List\n")
        sb.append("==================================\n")
        list.forEach { item ->
            val mark = if (item.isChecked) "[x]" else "[ ]"
            val source = item.sourceRecipeTitle?.let { " ($it)" } ?: ""
            sb.append("$mark ${item.name} — ${item.amount}$source\n")
        }
        return sb.toString().trim()
    }
}
