package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.PreloadedBreadMachineCycles
import com.example.data.model.RecipeCategory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Database(entities = [RecipeEntity::class, CustomRecipeEntity::class, FavoriteRecipeEntity::class, BreadMachineCycleTrackerEntity::class], version = 7, exportSchema = false)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recipeDao(): RecipeDao
    abstract fun customRecipeDao(): CustomRecipeDao
    abstract fun favoriteRecipeDao(): FavoriteRecipeDao
    abstract fun cycleTrackingDao(): BreadCycleTrackingDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "crustcraft_database"
                )
                    // FLAG (left intentionally): destructive migration means
                    // any future schema bump wipes custom recipes, favorites,
                    // and bake history. Real migrations need the exported
                    // schema history, which this repo does not contain.
                    .fallbackToDestructiveMigration()
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            // Prepopulate Room database with initial sourdough, specialty, cookies, official recipes, and cycle tracking
                            INSTANCE?.let { database ->
                                CoroutineScope(Dispatchers.IO).launch {
                                    seedInitialRecipes(
                                        database.recipeDao(),
                                        database.customRecipeDao(),
                                        database.favoriteRecipeDao(),
                                        database.cycleTrackingDao()
                                    )
                                }
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }

        suspend fun seedInitialRecipes(
            dao: RecipeDao,
            customDao: CustomRecipeDao? = null,
            favoriteDao: FavoriteRecipeDao? = null,
            cycleDao: BreadCycleTrackingDao? = null
        ) {
            withContext(Dispatchers.IO) {
                if (dao.getRecipeCount() == 0) {
                    val entities = PreloadedRecipes.RECIPES.map { RecipeEntity.fromDomain(it) }
                    dao.insertAll(entities)
                } else if (dao.getRecipeCountByCategory(RecipeCategory.COOKIES) == 0) {
                    // Ensure preloaded cookie recipes are added cleanly to existing databases
                    val cookieEntities = PreloadedRecipes.COOKIE_RECIPES.map { RecipeEntity.fromDomain(it) }
                    dao.insertAll(cookieEntities)
                }

                // Seed initial custom recipes into the custom_recipes Room table
                customDao?.let { cDao ->
                    if (cDao.getCustomRecipeCount() == 0) {
                        cDao.insertAllCustomRecipes(PreloadedCustomRecipes.INITIAL_CUSTOM_RECIPES)
                        // Also mirror into main recipes table so they are immediately searchable
                        val customEntities = PreloadedCustomRecipes.INITIAL_CUSTOM_RECIPES.map {
                            RecipeEntity.fromDomain(it.toDomain())
                        }
                        dao.insertAll(customEntities)
                    }
                }

                // Seed one starter favorite if the favorites table has never
                // held any row. (The old seed named three recipes that do not
                // exist in the catalog - "sf_sourdough_classic",
                // "hokkaido_milk_bread", "artisan_boule_country" - with
                // fabricated bake counts/history, and gated on the count of
                // currently-favorited rows, so un-favoriting everything made
                // the phantom seeds come back on the next launch.)
                favoriteDao?.let { fDao ->
                    if (fDao.getTotalFavoriteRowCount() == 0) {
                        fDao.insertAll(
                            listOf(
                                FavoriteRecipeEntity(
                                    recipeId = "sf_artisan_sourdough",
                                    isFavorite = true,
                                    bakeCount = 0,
                                    lastBakedAt = null
                                )
                            )
                        )
                    }
                }

                // Seed initial active bread machine cycle tracker in Room
                cycleDao?.let { cDao ->
                    if (cDao.getCycleCount() == 0) {
                        cDao.insertOrUpdate(
                            BreadMachineCycleTrackerEntity.fromCycle(
                                PreloadedBreadMachineCycles.WHITE_BREAD
                            )
                        )
                    }
                }
            }
        }
    }
}
