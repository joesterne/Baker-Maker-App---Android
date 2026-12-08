package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.BreadMachineCycleTrackerEntity
import com.example.data.local.PreloadedRecipes
import com.example.data.model.BakingStage
import com.example.data.model.BakingStageType
import com.example.data.model.BreadMachineCycle
import com.example.data.model.BreadMakerModel
import com.example.data.model.BreadRecipe
import com.example.data.model.BreadStageTimer
import com.example.data.model.CrustShade
import com.example.data.model.IngredientAlert
import com.example.data.model.LoafSize
import com.example.data.model.MachineState
import com.example.data.model.MachineTelemetry
import com.example.data.model.PreloadedBreadMachineCycles
import com.example.data.model.PreloadedTimerRoutines
import com.example.data.model.RecipeCategory
import com.example.data.model.RecipeIngredient
import com.example.data.model.ShoppingListItem
import com.example.data.model.StageTimersState
import com.example.data.model.StepCompletionAlert
import com.example.data.model.TemporaryShoppingListStore
import com.example.data.model.TimerRoutine
import com.example.data.model.TimerStageCategory
import com.example.data.model.ZojirushiMenuCourse
import com.example.data.repository.RecipeRepository
import com.example.notification.BreadNotificationHelper
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class BreadMakerViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: RecipeRepository
    private val notificationHelper: BreadNotificationHelper = BreadNotificationHelper(application)
    private val easterEggManager: com.example.data.eastereggs.EasterEggManager =
        com.example.data.eastereggs.EasterEggManager.getInstance(application)

    val easterEggState: StateFlow<com.example.data.eastereggs.EasterEggUiState> = easterEggManager.state

    private var titleTapCount = 0
    private var lastTitleTapMs = 0L
    private var firmwareTapCount = 0
    private var lastFirmwareTapMs = 0L
    private var lidPeekCount = 0

    private val _telemetry = MutableStateFlow(MachineTelemetry())
    val telemetry: StateFlow<MachineTelemetry> = _telemetry.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _customSearchQuery = MutableStateFlow("")
    val customSearchQuery: StateFlow<String> = _customSearchQuery.asStateFlow()

    private val _selectedCategory = MutableStateFlow(RecipeCategory.ALL)
    val selectedCategory: StateFlow<RecipeCategory> = _selectedCategory.asStateFlow()

    private val _selectedRecipe = MutableStateFlow<BreadRecipe?>(null)
    val selectedRecipe: StateFlow<BreadRecipe?> = _selectedRecipe.asStateFlow()

    // Alert history / snackbar message
    private val _userFeedbackMessage = MutableStateFlow<String?>(null)
    val userFeedbackMessage: StateFlow<String?> = _userFeedbackMessage.asStateFlow()

    // Bread Stage Countdown Timer State
    private val _stageTimersState = MutableStateFlow(StageTimersState())
    val stageTimersState: StateFlow<StageTimersState> = _stageTimersState.asStateFlow()

    // Temporary In-Session Shopping List
    private val shoppingListStore = TemporaryShoppingListStore()
    val shoppingListItems: StateFlow<List<ShoppingListItem>> = shoppingListStore.items

    private var stageCountdownJob: Job? = null
    private var tickerJob: Job? = null
    private var trackedCycleJob: Job? = null

    init {
        val db = AppDatabase.getDatabase(application)
        repository = RecipeRepository(
            db.recipeDao(),
            db.customRecipeDao(),
            db.favoriteRecipeDao(),
            db.cycleTrackingDao()
        )

        viewModelScope.launch {
            repository.ensureSeeded()
        }

        // Default to San Francisco Sourdough as active preview recipe
        val defaultRecipe = PreloadedRecipes.SOURDOUGH_RECIPES.first()
        loadRecipe(defaultRecipe)
    }

    // Reactive flow of active bread machine cycle tracker persisted in Room
    val activeCycleTracker: StateFlow<BreadMachineCycleTrackerEntity?> = repository.activeCycleTracker
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = BreadMachineCycleTrackerEntity.fromCycle(PreloadedBreadMachineCycles.WHITE_BREAD)
        )

    val sourdoughRecipes: StateFlow<List<BreadRecipe>> = repository.sourdoughRecipes
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PreloadedRecipes.SOURDOUGH_RECIPES
        )

    val recipes: StateFlow<List<BreadRecipe>> = repository.allRecipes
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PreloadedRecipes.RECIPES
        )

    // Reactive flow of custom bread recipes stored in Room
    val customRecipes: StateFlow<List<BreadRecipe>> = repository.customRecipes
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    // Direct Room query search results for custom bread recipes
    @OptIn(ExperimentalCoroutinesApi::class)
    val searchedCustomRecipes: StateFlow<List<BreadRecipe>> = _customSearchQuery
        .flatMapLatest { query ->
            if (query.isBlank()) {
                repository.customRecipes
            } else {
                repository.searchCustomRecipes(query)
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    @OptIn(FlowPreview::class)
    val filteredRecipes: StateFlow<List<BreadRecipe>> = combine(
        recipes,
        _searchQuery.debounce { if (it.isEmpty()) 0L else 120L },
        _selectedCategory
    ) { all, query, category ->
        val trimmedQuery = query.trim()
        val isBlank = trimmedQuery.isEmpty()

        val filtered = if (isBlank && category == RecipeCategory.ALL) {
            all
        } else {
            all.filter { recipe ->
                val matchesCategory = when (category) {
                    RecipeCategory.ALL -> true
                    RecipeCategory.FAVORITES -> recipe.isFavorite || recipe.bakeCount > 0
                    RecipeCategory.CUSTOM -> recipe.isCustom
                    else -> recipe.category == category
                }
                if (!matchesCategory) return@filter false
                if (isBlank) return@filter true

                recipe.title.contains(trimmedQuery, ignoreCase = true) ||
                        recipe.primaryFlour.contains(trimmedQuery, ignoreCase = true) ||
                        recipe.specialtyFlours.any { it.contains(trimmedQuery, ignoreCase = true) } ||
                        recipe.description.contains(trimmedQuery, ignoreCase = true)
            }
        }
        if (category == RecipeCategory.FAVORITES) {
            filtered.sortedWith(
                compareByDescending<BreadRecipe> { it.bakeCount }
                    .thenByDescending { it.isFavorite }
                    .thenBy { it.title }
            )
        } else {
            filtered
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PreloadedRecipes.RECIPES
    )

    // Pre-computed counts per recipe category computed in a single O(N) pass
    val categoryCounts: StateFlow<Map<RecipeCategory, Int>> = recipes.map { all ->
        val counts = java.util.EnumMap<RecipeCategory, Int>(RecipeCategory::class.java)
        var favCount = 0
        var customCount = 0
        for (recipe in all) {
            if (recipe.isFavorite || recipe.bakeCount > 0) favCount++
            if (recipe.isCustom) customCount++
            val cat = recipe.category
            counts[cat] = (counts[cat] ?: 0) + 1
        }
        counts[RecipeCategory.ALL] = all.size
        counts[RecipeCategory.FAVORITES] = favCount
        counts[RecipeCategory.CUSTOM] = customCount
        counts
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyMap()
    )

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onCustomSearchQueryChange(query: String) {
        _customSearchQuery.value = query
    }

    fun onCategorySelect(category: RecipeCategory) {
        _selectedCategory.value = category
    }

    fun selectRecipeForDetail(recipe: BreadRecipe?) {
        _selectedRecipe.value = recipe
    }

    fun clearFeedback() {
        _userFeedbackMessage.value = null
    }

    fun showFeedback(msg: String) {
        _userFeedbackMessage.value = msg
    }

    fun selectBreadMakerModel(model: BreadMakerModel) {
        _telemetry.update { current ->
            current.copy(
                model = model,
                machineName = model.modelName,
                connectionType = if (model.isZojirushi) "Bluetooth 5.2 LE (Zojirushi Connect)" else "Bluetooth 5.2 LE",
                selectedLoafSize = model.defaultLoafSize,
                lidHeaterActive = model.hasLidHeater && current.isCurrentStageBaking
            )
        }
        showFeedback("Bread maker model set to ${model.shortName}")
    }

    fun setZojirushiMenuCourse(course: ZojirushiMenuCourse) {
        _telemetry.update { it.copy(zojirushiMenuCourse = course) }
        showFeedback("Zojirushi Course #${course.courseNumber}: ${course.courseName}")
    }

    fun setHomemadeMemorySlot(slot: Int) {
        val clamped = slot.coerceIn(1, 3)
        _telemetry.update { it.copy(homemadeMemorySlot = clamped) }
        showFeedback("Zojirushi Memory Slot #$clamped selected")
    }

    fun markTwinPaddlesRemoved() {
        _telemetry.update { it.copy(paddleRemoved = true, twinPaddlesRemoved = true, activeAlert = null) }
        showFeedback("Twin kneading blades extracted from Zojirushi pan. Ready for final proof.")
    }

    // Machine Hardware Telemetry Actions
    fun toggleConnection() {
        _telemetry.update { current ->
            val newConnected = !current.isConnected
            current.copy(
                isConnected = newConnected,
                state = if (!newConnected && current.state == MachineState.RUNNING) MachineState.PAUSED else current.state
            )
        }
        showFeedback(if (_telemetry.value.isConnected) "Connected to ${_telemetry.value.machineName}" else "Disconnected from bread machine")
    }

    fun toggleLid() {
        _telemetry.update { it.copy(lidOpen = !it.lidOpen) }
        val isOpen = _telemetry.value.lidOpen
        if (isOpen) {
            lidPeekCount++
            if (lidPeekCount == 5) {
                lidPeekCount = 0
                easterEggManager.unlock(com.example.data.eastereggs.BakerEasterEgg.LID_PEEK_GREMLIN)
                showFeedback("👀 Stop peeking! Every lid lift costs your sourdough 20°F of oven spring!")
                return
            }
        }
        if (isOpen && _telemetry.value.state == MachineState.RUNNING) {
            showFeedback("⚠️ Warning: Lid opened during baking cycle. Heat loss in chamber!")
        } else {
            showFeedback(if (isOpen) "Inspection lid opened" else "Lid securely closed")
        }
    }

    fun togglePanLock() {
        _telemetry.update { it.copy(panLocked = !it.panLocked) }
        showFeedback(if (_telemetry.value.panLocked) "Bread pan locked into drive motor" else "Bread pan unlocked")
    }

    fun toggleInteriorLamp() {
        _telemetry.update { it.copy(interiorLampOn = !it.interiorLampOn) }
    }

    fun setSimulationSpeed(speed: Int) {
        _telemetry.update { it.copy(simulationSpeed = speed.coerceIn(1, 60)) }
        showFeedback("Simulation speed set to ${speed}x")
    }

    fun setCrustShade(shade: CrustShade) {
        _telemetry.update { current ->
            val updated = current.copy(selectedCrust = shade)
            recalculateTargetTemp(updated)
        }
        showFeedback("Crust set to ${shade.label}: ${shade.description}")
    }

    fun setLoafSize(size: LoafSize) {
        _telemetry.update { it.copy(selectedLoafSize = size) }
        showFeedback("Loaf weight set to ${size.label} (${size.weightGrams}g)")
    }

    fun adjustProofTemp(deltaF: Int) {
        _telemetry.update { current ->
            val newOffset = (current.proofTempOffsetF + deltaF).coerceIn(-15, 15)
            val updated = current.copy(proofTempOffsetF = newOffset)
            recalculateTargetTemp(updated)
        }
    }

    fun adjustBakeTemp(deltaF: Int) {
        _telemetry.update { current ->
            val newOffset = (current.bakeTempOffsetF + deltaF).coerceIn(-40, 40)
            val updated = current.copy(bakeTempOffsetF = newOffset)
            recalculateTargetTemp(updated)
        }
    }

    fun toggleCrustBooster() {
        _telemetry.update { current ->
            val newBoost = !current.crustBoosterActive
            val updated = current.copy(crustBoosterActive = newBoost)
            recalculateTargetTemp(updated)
        }
        val isBoost = _telemetry.value.crustBoosterActive
        showFeedback(if (isBoost) "🔥 Crust Booster ON (+20°F radiant top element)" else "Crust Booster OFF")
    }

    fun togglePaddleRemovalReminder(enabled: Boolean) {
        _telemetry.update { it.copy(paddleRemovalReminderEnabled = enabled) }
    }

    // Measurement & Converter Preferences
    fun updateConverterSettings(settings: com.example.data.model.ConverterSettings) {
        _telemetry.update { it.copy(converterSettings = settings) }
        showFeedback("Measurement converter preferences updated")
    }

    fun setPreferredUnitSystem(unitSystem: com.example.data.model.UnitSystem) {
        _telemetry.update {
            it.copy(converterSettings = it.converterSettings.copy(preferredUnitSystem = unitSystem))
        }
        showFeedback("Unit preference set to ${unitSystem.label}")
    }

    fun setDefaultConverterLiquid(liquid: com.example.data.model.LiquidDensityItem) {
        _telemetry.update {
            it.copy(converterSettings = it.converterSettings.copy(defaultLiquid = liquid))
        }
        showFeedback("Default liquid converter set to ${liquid.displayName}")
    }

    fun setCupStandard(cupMl: Double) {
        _telemetry.update {
            it.copy(converterSettings = it.converterSettings.copy(cupStandardMl = cupMl))
        }
        showFeedback("Cup standard set to ${cupMl.toInt()} mL")
    }

    fun toggleAutoHydrationDisplay(enabled: Boolean) {
        _telemetry.update {
            it.copy(converterSettings = it.converterSettings.copy(autoDisplayHydrationPercentage = enabled))
        }
    }

    fun setDelayTimer(minutes: Int) {
        _telemetry.update { it.copy(delayStartMinutes = minutes.coerceAtLeast(0)) }
        if (minutes > 0) {
            val hours = minutes / 60
            val mins = minutes % 60
            showFeedback("Delay start timer set: baking begins in ${hours}h ${mins}m")
        } else {
            showFeedback("Delay timer cleared")
        }
    }

    fun loadRecipe(recipe: BreadRecipe) {
        stopBakingCycle()
        val totalSecs = recipe.stages.sumOf { it.durationMinutes * 60 }
        val firstStage = recipe.stages.firstOrNull()
        val firstStageSecs = (firstStage?.durationMinutes ?: 0) * 60

        _telemetry.update { current ->
            val updated = current.copy(
                activeRecipe = recipe,
                selectedCrust = recipe.defaultCrust,
                selectedLoafSize = recipe.defaultLoafSize,
                currentStageIndex = 0,
                stageElapsedSeconds = 0,
                stageDurationSeconds = firstStageSecs,
                totalElapsedSeconds = 0,
                totalDurationSeconds = totalSecs,
                state = MachineState.IDLE,
                activeAlert = null,
                paddleRemoved = false,
                motorRpm = 0,
                heatingElementActive = false
            )
            recalculateTargetTemp(updated)
        }
        showFeedback("Loaded \"${recipe.title}\" program into bread maker")
    }

    fun startBakingCycle() {
        val current = _telemetry.value
        if (!current.isConnected) {
            showFeedback("⚠️ Cannot start: Connect to CrustMaster bread maker first!")
            return
        }
        if (!current.panLocked) {
            showFeedback("⚠️ Lock the bread pan into base before starting motor!")
            return
        }

        _telemetry.update { it.copy(state = MachineState.RUNNING) }
        startTicker()
        current.activeRecipe?.let { recordRecipeBake(it.id) }
        showFeedback("Baking cycle started: ${current.activeRecipe?.title ?: "Program"}")
        checkForStageAlert(current.currentStageIndex, isStageStart = true)
        // The Dashboard has two cycle engines (this telemetry simulation and
        // the Room-backed tracker) with two separate Start buttons, and
        // neither used to start the other - starting here also starts the
        // tracker so its add-in alarm / notification pipeline runs.
        startTrackedCycle()
    }

    fun pauseBakingCycle() {
        _telemetry.update { it.copy(state = MachineState.PAUSED, motorRpm = 0, heatingElementActive = false) }
        showFeedback("Baking cycle paused. Press Resume to continue.")
    }

    fun resumeBakingCycle() {
        _telemetry.update { it.copy(state = MachineState.RUNNING) }
        startTicker()
        showFeedback("Baking cycle resumed")
    }

    fun stopBakingCycle() {
        tickerJob?.cancel()
        tickerJob = null
        _telemetry.update { current ->
            current.copy(
                state = MachineState.IDLE,
                stageElapsedSeconds = 0,
                totalElapsedSeconds = 0,
                currentStageIndex = 0,
                motorRpm = 0,
                heatingElementActive = false,
                activeAlert = null
            )
        }
        showFeedback("Baking cycle cancelled")
    }

    fun skipToNextStage() {
        val current = _telemetry.value
        val recipe = current.activeRecipe ?: return
        val nextIndex = current.currentStageIndex + 1

        if (nextIndex < recipe.stages.size) {
            transitionToStage(nextIndex)
            showFeedback("Skipped to: ${recipe.stages[nextIndex].title}")
        } else {
            completeCycle()
        }
    }

    fun jumpToStage(stageIndex: Int) {
        val recipe = _telemetry.value.activeRecipe ?: return
        if (stageIndex in recipe.stages.indices) {
            transitionToStage(stageIndex)
            showFeedback("Jumped to: ${recipe.stages[stageIndex].title}")
        }
    }

    fun dismissCurrentAlert() {
        _telemetry.update { it.copy(activeAlert = null) }
    }

    fun dismissStepCompletionAlert() {
        _telemetry.update { it.copy(activeStepCompletionAlert = null) }
    }

    fun proceedToNextStep() {
        _telemetry.update { it.copy(activeStepCompletionAlert = null) }
        skipToNextStage()
    }

    fun extendCurrentStage(minutes: Int) {
        val extraSecs = minutes * 60
        _telemetry.update { current ->
            current.copy(
                stageDurationSeconds = current.stageDurationSeconds + extraSecs,
                totalDurationSeconds = current.totalDurationSeconds + extraSecs,
                activeStepCompletionAlert = null
            )
        }
        showFeedback("Proofing extended by +$minutes minutes")
    }

    fun testProofingCountdownAlert() {
        val recipe = _telemetry.value.activeRecipe ?: PreloadedRecipes.SOURDOUGH_RECIPES.first()
        // Was stages[4]: crashed with IndexOutOfBoundsException for the
        // 4-stage recipes that have no RISE_3 stage.
        val proofStage = recipe.stages.find { it.type == BakingStageType.RISE_3 }
            ?: recipe.stages.getOrNull(4)
            ?: recipe.stages.last()
        val nextStage = recipe.stages.find { it.type == BakingStageType.BAKE }

        val alert = StepCompletionAlert(
            completedStage = proofStage,
            nextStage = nextStage,
            isProofing = true,
            isBaking = false,
            title = "Final Proof Complete! 🍞",
            message = "Sourdough has crowned to full volume. Poke test: dough gently springs back. Time to score dome with razor and begin baking.",
            actionPrompt = "Score Top & Start Bake"
        )

        notificationHelper.sendStepCompleteNotification(
            completedStageName = proofStage.title,
            nextStageName = nextStage?.title,
            guidance = alert.message,
            isProofingStep = true
        )

        _telemetry.update { it.copy(activeStepCompletionAlert = alert) }
        showFeedback("⏰ Step complete alert triggered: Sourdough Final Proof!")
    }

    fun testIngredientNotification() {
        val recipe = _telemetry.value.activeRecipe ?: PreloadedRecipes.RECIPES.first()
        val stage = recipe.stages.find { it.hasIngredientAlert } ?: recipe.stages.first()
        val title = stage.alertTitle ?: "Ingredient Chime"
        val desc = stage.alertDescription ?: "Dispenser chime: Add seeds & butter now!"

        notificationHelper.sendIngredientAlert(
            title = title,
            message = desc,
            stageName = stage.title,
            itemsToAdd = listOf("50g Toasted Walnuts", "35g Chilled Diced Butter")
        )

        _telemetry.update {
            it.copy(
                activeAlert = IngredientAlert(
                    title = title,
                    message = desc,
                    stageType = stage.type,
                    itemsToAdd = listOf("Toasted Walnuts / Dried Cranberries", "Cold Chilled Butter")
                )
            )
        }
        showFeedback("🔔 Sent push notification & vibration alert!")
    }

    fun markPaddleRemoved() {
        _telemetry.update { it.copy(paddleRemoved = true, activeAlert = null) }
        showFeedback("Kneading blade marked as removed. Dough continues proofing.")
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            while (isActive && _telemetry.value.state == MachineState.RUNNING) {
                val speed = _telemetry.value.simulationSpeed
                delay(1000L) // 1 real second tick
                advanceTimer(secondsDelta = speed)
            }
        }
    }

    private fun advanceTimer(secondsDelta: Int) {
        var nextStageAlertIndex: Int? = null
        var cycleFinished = false

        _telemetry.update { current ->
            if (current.state != MachineState.RUNNING) return@update current
            val recipe = current.activeRecipe ?: return@update current
            val stage = recipe.stages.getOrNull(current.currentStageIndex) ?: return@update current

            val newStageElapsed = current.stageElapsedSeconds + secondsDelta
            val newTotalElapsed = current.totalElapsedSeconds + secondsDelta

            // Update motor RPM and heating based on stage
            val currentMotorRpm = when (stage.type) {
                BakingStageType.KNEAD_1 -> 45
                BakingStageType.KNEAD_2 -> 115
                BakingStageType.PUNCH_DOWN -> 30
                else -> 0
            }
            val leftBlade = if (current.model.bladeCount == 2) currentMotorRpm else currentMotorRpm
            val rightBlade = if (current.model.bladeCount == 2) currentMotorRpm else 0

            val isHeating = stage.heatingPowerPercent > 0 || stage.type == BakingStageType.BAKE
            val isBaking = stage.type == BakingStageType.BAKE
            val lidHeater = isBaking && (current.model.hasLidHeater || current.crustBoosterActive)
            val baseHeater = isHeating

            // Simulate realistic chamber temperature curve towards target
            val target = current.chamberTargetTempF
            val currentTemp = current.chamberTempF
            val tempDiff = target - currentTemp
            val tempStep = (tempDiff * 0.08f * (secondsDelta / 1f)).coerceIn(-4f * secondsDelta, 4f * secondsDelta)
            val newChamberTemp = (currentTemp + tempStep).coerceIn(70f, 420f)

            if (newStageElapsed >= current.stageDurationSeconds) {
                // Stage complete! Transition will happen
                val nextIndex = current.currentStageIndex + 1
                if (nextIndex < recipe.stages.size) {
                    val nextStage = recipe.stages[nextIndex]
                    val nextStageSecs = nextStage.durationMinutes * 60

                    val isProofing = stage.type in listOf(BakingStageType.RISE_1, BakingStageType.RISE_2, BakingStageType.RISE_3, BakingStageType.REST_AUTOLYSE)
                    val isBaking = stage.type == BakingStageType.BAKE

                    val (stepTitle, stepMsg, actionPrompt) = when (stage.type) {
                        BakingStageType.REST_AUTOLYSE -> Triple(
                            "Autolyse Rest Complete! 🌾",
                            "Flour hydration finished. Next: Gluten development kneading.",
                            "Continue Knead"
                        )
                        BakingStageType.RISE_1 -> Triple(
                            "Bulk Fermentation Complete! ⏳",
                            "Bulk rise finished. Dough has expanded with wild yeast carbon dioxide. Ready for degas & shaping.",
                            "Degas Dough"
                        )
                        BakingStageType.RISE_2 -> Triple(
                            "Second Rise Complete! ⏳",
                            "Intermediate proofing finished. Dough structure has rested.",
                            "Final Proof"
                        )
                        BakingStageType.RISE_3 -> Triple(
                            "Final Proof Complete! 🍞",
                            "Sourdough dome has finished rising. Ready to slash top with razor and mist for blistered crust.",
                            "Score & Bake"
                        )
                        BakingStageType.BAKE -> Triple(
                            "Baking Complete! 🔥",
                            "Artisan crust has fully browned. Unmold within 15 minutes.",
                            "Done"
                        )
                        else -> Triple(
                            "Step Complete: ${stage.title} ⏰",
                            "Completed ${stage.durationMinutes}-min cycle for ${stage.title}. Next: ${nextStage.title}.",
                            "Next Step"
                        )
                    }

                    val stepAlert = StepCompletionAlert(
                        completedStage = stage,
                        nextStage = nextStage,
                        isProofing = isProofing,
                        isBaking = isBaking,
                        title = stepTitle,
                        message = stepMsg,
                        actionPrompt = actionPrompt
                    )

                    notificationHelper.sendStepCompleteNotification(
                        completedStageName = stage.title,
                        nextStageName = nextStage.title,
                        guidance = stepMsg,
                        isProofingStep = isProofing
                    )

                    nextStageAlertIndex = nextIndex
                    val updated = current.copy(
                        currentStageIndex = nextIndex,
                        stageElapsedSeconds = 0,
                        stageDurationSeconds = nextStageSecs,
                        totalElapsedSeconds = newTotalElapsed,
                        chamberTempF = newChamberTemp,
                        motorRpm = currentMotorRpm,
                        leftBladeRpm = leftBlade,
                        rightBladeRpm = rightBlade,
                        heatingElementActive = isHeating,
                        baseHeaterActive = baseHeater,
                        lidHeaterActive = lidHeater,
                        activeStepCompletionAlert = stepAlert
                    )
                    recalculateTargetTemp(updated)
                } else {
                    // All stages complete
                    cycleFinished = true
                    current.copy(
                        state = MachineState.COMPLETED,
                        stageElapsedSeconds = current.stageDurationSeconds,
                        totalElapsedSeconds = current.totalDurationSeconds,
                        motorRpm = 0,
                        leftBladeRpm = 0,
                        rightBladeRpm = 0,
                        heatingElementActive = false,
                        baseHeaterActive = false,
                        lidHeaterActive = false
                    )
                }
            } else {
                current.copy(
                    stageElapsedSeconds = newStageElapsed,
                    totalElapsedSeconds = newTotalElapsed,
                    chamberTempF = newChamberTemp,
                    motorRpm = currentMotorRpm,
                    leftBladeRpm = leftBlade,
                    rightBladeRpm = rightBlade,
                    heatingElementActive = isHeating,
                    baseHeaterActive = baseHeater,
                    lidHeaterActive = lidHeater
                )
            }
        }

        if (cycleFinished) {
            completeCycle()
        } else if (nextStageAlertIndex != null) {
            checkForStageAlert(nextStageAlertIndex!!, isStageStart = true)
        }
    }

    private fun transitionToStage(index: Int) {
        val current = _telemetry.value
        val recipe = current.activeRecipe ?: return
        val targetStage = recipe.stages.getOrNull(index) ?: return

        // Calculate total elapsed up to start of this stage
        var priorElapsed = 0
        for (i in 0 until index) {
            priorElapsed += recipe.stages[i].durationMinutes * 60
        }

        _telemetry.update { curr ->
            val updated = curr.copy(
                currentStageIndex = index,
                stageElapsedSeconds = 0,
                stageDurationSeconds = targetStage.durationMinutes * 60,
                totalElapsedSeconds = priorElapsed,
                activeAlert = null
            )
            recalculateTargetTemp(updated)
        }
        checkForStageAlert(index, isStageStart = true)
    }

    private fun checkForStageAlert(stageIndex: Int, isStageStart: Boolean) {
        val current = _telemetry.value
        val recipe = current.activeRecipe ?: return
        val stage = recipe.stages.getOrNull(stageIndex) ?: return

        if (stage.hasIngredientAlert && isStageStart) {
            val alertTitle = stage.alertTitle ?: "Ingredient Alert"
            val alertDesc = stage.alertDescription ?: "Add ingredients for ${stage.title}"

            // Filter ingredients assigned to this stage
            val itemsForStage = recipe.ingredients
                .filter { it.stageToAdd == stage.type }
                .map { "${it.amount} ${it.name}" }

            val alert = IngredientAlert(
                title = alertTitle,
                message = alertDesc,
                stageType = stage.type,
                itemsToAdd = itemsForStage
            )

            _telemetry.update { it.copy(activeAlert = alert) }
            notificationHelper.sendIngredientAlert(
                title = alertTitle,
                message = alertDesc,
                stageName = stage.title,
                itemsToAdd = itemsForStage
            )
        } else if (stage.type == BakingStageType.PUNCH_DOWN && current.paddleRemovalReminderEnabled) {
            val isZojirushi = current.model.isZojirushi
            val hasTwinPaddles = current.model.bladeCount == 2
            val alert = IngredientAlert(
                title = if (hasTwinPaddles) "${current.model.shortName}: Remove Twin Paddles" else if (isZojirushi) "${current.model.shortName}: Remove Kneading Blade" else "Paddle Extraction Reminder",
                message = if (hasTwinPaddles) {
                    "Extract both kneading blades (Left & Right paddles) from the ${current.model.panType} before final proof to avoid holes in your ${current.model.defaultLoafCapacity}."
                } else {
                    "Extract the metal kneading blade from the pan now before final proof so the loaf bakes without a bottom hole."
                },
                stageType = stage.type,
                itemsToAdd = emptyList()
            )
            _telemetry.update { it.copy(activeAlert = alert) }
            notificationHelper.sendIngredientAlert(
                title = alert.title,
                message = alert.message,
                stageName = stage.title,
                itemsToAdd = emptyList()
            )
        }
    }

    private fun completeCycle() {
        tickerJob?.cancel()
        tickerJob = null
        val recipeTitle = _telemetry.value.activeRecipe?.title ?: "Loaf"
        notificationHelper.sendBakeCompleteNotification(recipeTitle)
        _telemetry.update {
            it.copy(
                state = MachineState.COMPLETED,
                motorRpm = 0,
                heatingElementActive = false,
                activeAlert = IngredientAlert(
                    title = "Baking Finished! 🎉",
                    message = "Your golden crust bread is ready. Remove the pan within 15 minutes to preserve crispy crust texture.",
                    stageType = BakingStageType.KEEP_WARM,
                    itemsToAdd = emptyList()
                )
            )
        }
        showFeedback("🎉 Baking complete! Remove loaf from pan.")
    }

    private fun recalculateTargetTemp(telemetry: MachineTelemetry): MachineTelemetry {
        val stage = telemetry.activeRecipe?.stages?.getOrNull(telemetry.currentStageIndex)
        if (stage == null) {
            return telemetry.copy(chamberTargetTempF = 75f)
        }

        var baseTarget = stage.targetTempF.toFloat()
        // Apply crust offsets and user adjustments
        if (stage.type == BakingStageType.BAKE) {
            baseTarget += telemetry.selectedCrust.bakeTempOffset
            baseTarget += telemetry.bakeTempOffsetF
            if (telemetry.crustBoosterActive) {
                baseTarget += 20f
            }
        } else if (stage.type in listOf(BakingStageType.RISE_1, BakingStageType.RISE_2, BakingStageType.RISE_3)) {
            baseTarget += telemetry.proofTempOffsetF
        }

        return telemetry.copy(chamberTargetTempF = baseTarget)
    }

    // Custom Recipe Creation & Management (Room Database)
    fun saveCustomRecipe(recipe: BreadRecipe) {
        viewModelScope.launch {
            repository.saveCustomRecipe(recipe)
            showFeedback("Saved custom recipe \"${recipe.title}\" to Room database")
        }
    }

    fun deleteCustomRecipe(recipeId: String) {
        viewModelScope.launch {
            repository.deleteCustomRecipe(recipeId)
            showFeedback("Deleted custom recipe from Room database")
        }
    }

    fun updateRecipePhoto(recipeId: String, photoUri: String?) {
        viewModelScope.launch {
            repository.updateRecipePhoto(recipeId, photoUri)
            if (_telemetry.value.activeRecipe?.id == recipeId) {
                _telemetry.update { current ->
                    current.copy(activeRecipe = current.activeRecipe?.copy(photoUri = photoUri))
                }
            }
            showFeedback(if (photoUri != null) "Saved loaf photo to recipe" else "Removed loaf photo")
        }
    }

    fun toggleFavoriteRecipe(recipeId: String) {
        viewModelScope.launch {
            val allList = recipes.value
            val target = allList.find { it.id == recipeId }
                ?: sourdoughRecipes.value.find { it.id == recipeId }
                ?: customRecipes.value.find { it.id == recipeId }
            val currentFav = target?.isFavorite ?: false
            repository.toggleFavorite(recipeId, currentFav)
            val updatedStatus = !currentFav
            val name = target?.title ?: "Recipe"
            showFeedback(
                if (updatedStatus) "⭐ Added \"$name\" to Favorites" else "Removed \"$name\" from Favorites"
            )
        }
    }

    fun recordRecipeBake(recipeId: String) {
        viewModelScope.launch {
            repository.recordBake(recipeId)
        }
    }

    // ==========================================
    // Bread Stage Countdown Timer Operations
    // ==========================================

    fun selectTimerRoutine(routine: TimerRoutine) {
        stageCountdownJob?.cancel()
        stageCountdownJob = null
        _stageTimersState.update {
            it.copy(
                activeRoutine = routine,
                currentStageIndex = 0,
                isRunning = false,
                completedAlert = null
            )
        }
        showFeedback("Loaded schedule: ${routine.title}")
    }

    fun selectStage(index: Int) {
        val count = _stageTimersState.value.activeRoutine.stages.size
        if (index in 0 until count) {
            _stageTimersState.update { it.copy(currentStageIndex = index) }
        }
    }

    fun startStageCountdown() {
        if (_stageTimersState.value.isRunning) return
        // Guard the final-stage loop: after the last stage completes, the
        // state keeps currentStageIndex on that completed 0-second stage,
        // and the completion dialog's "Start Next Step" used to restart it -
        // instantly re-completing, re-notifying, and re-showing the dialog.
        val currentStage = _stageTimersState.value.currentStage
        if (currentStage != null && currentStage.isCompleted && currentStage.remainingSeconds <= 0) {
            showFeedback("All stages complete - reset or select another stage to run a new countdown")
            return
        }
        _stageTimersState.update { it.copy(isRunning = true) }
        startStageCountdownTicker()
        val stageName = _stageTimersState.value.currentStage?.name ?: "Stage"
        showFeedback("Started countdown: $stageName")
    }

    fun pauseStageCountdown() {
        stageCountdownJob?.cancel()
        stageCountdownJob = null
        _stageTimersState.update { it.copy(isRunning = false) }
        showFeedback("Timer paused")
    }

    fun resumeStageCountdown() {
        startStageCountdown()
    }

    fun resetCurrentStageCountdown() {
        stageCountdownJob?.cancel()
        stageCountdownJob = null
        _stageTimersState.update { state ->
            val active = state.currentStage ?: return@update state
            val updated = state.activeRoutine.stages.toMutableList()
            updated[state.currentStageIndex] = active.copy(
                remainingSeconds = active.targetDurationSeconds,
                isRunning = false,
                isCompleted = false
            )
            state.copy(
                activeRoutine = state.activeRoutine.copy(stages = updated),
                isRunning = false
            )
        }
        showFeedback("Reset timer to original duration")
    }

    fun adjustCurrentStageCountdown(deltaSeconds: Int) {
        _stageTimersState.update { state ->
            val active = state.currentStage ?: return@update state
            val newRemaining = (active.remainingSeconds + deltaSeconds).coerceAtLeast(0)
            val updated = state.activeRoutine.stages.toMutableList()
            updated[state.currentStageIndex] = active.copy(remainingSeconds = newRemaining)
            state.copy(activeRoutine = state.activeRoutine.copy(stages = updated))
        }
        val mins = deltaSeconds / 60
        showFeedback(if (deltaSeconds > 0) "+$mins min added" else "$mins min adjusted")
    }

    fun setStageDuration(stageIndex: Int, newSeconds: Int) {
        val clamped = newSeconds.coerceIn(10, 86400) // 10s to 24h
        _stageTimersState.update { state ->
            if (stageIndex !in state.activeRoutine.stages.indices) return@update state
            val updated = state.activeRoutine.stages.toMutableList()
            val old = updated[stageIndex]
            updated[stageIndex] = old.copy(
                targetDurationSeconds = clamped,
                remainingSeconds = clamped,
                isCompleted = false
            )
            state.copy(activeRoutine = state.activeRoutine.copy(stages = updated))
        }
        showFeedback("Updated timer target duration")
    }

    fun skipToNextStageTimer() {
        _stageTimersState.update { state ->
            val nextIndex = state.currentStageIndex + 1
            if (nextIndex < state.activeRoutine.stages.size) {
                state.copy(currentStageIndex = nextIndex, completedAlert = null)
            } else state
        }
        val stageName = _stageTimersState.value.currentStage?.name ?: "Next Stage"
        showFeedback("Advanced to: $stageName")
    }

    fun previousStageTimer() {
        _stageTimersState.update { state ->
            val prevIndex = (state.currentStageIndex - 1).coerceAtLeast(0)
            state.copy(currentStageIndex = prevIndex, completedAlert = null)
        }
    }

    fun addCustomStageTimer(name: String, category: TimerStageCategory, durationSeconds: Int, tips: String) {
        val newStage = BreadStageTimer(
            name = name.ifBlank { "Custom Stage" },
            category = category,
            targetDurationSeconds = durationSeconds.coerceAtLeast(30),
            bakerTips = tips
        )
        _stageTimersState.update { state ->
            val updated = state.activeRoutine.stages + newStage
            state.copy(activeRoutine = state.activeRoutine.copy(stages = updated))
        }
        showFeedback("Added \"${newStage.name}\" to timer routine")
    }

    fun deleteStageTimer(stageIndex: Int) {
        _stageTimersState.update { state ->
            if (state.activeRoutine.stages.size <= 1) {
                return@update state // Keep at least one stage
            }
            val updated = state.activeRoutine.stages.toMutableList()
            updated.removeAt(stageIndex)
            val newIndex = state.currentStageIndex.coerceAtMost(updated.size - 1)
            state.copy(activeRoutine = state.activeRoutine.copy(stages = updated), currentStageIndex = newIndex)
        }
        showFeedback("Removed stage timer")
    }

    fun dismissStageTimerAlert() {
        _stageTimersState.update { it.copy(completedAlert = null) }
    }

    private fun startStageCountdownTicker() {
        stageCountdownJob?.cancel()
        stageCountdownJob = viewModelScope.launch {
            while (isActive && _stageTimersState.value.isRunning) {
                delay(1000L)
                val current = _stageTimersState.value
                val activeStage = current.currentStage
                if (activeStage == null) {
                    _stageTimersState.update { it.copy(isRunning = false) }
                    break
                }

                val newRemaining = activeStage.remainingSeconds - 1
                if (newRemaining <= 0) {
                    val completedStage = activeStage.copy(remainingSeconds = 0, isCompleted = true, isRunning = false)
                    val updatedStages = current.activeRoutine.stages.toMutableList()
                    updatedStages[current.currentStageIndex] = completedStage
                    val nextIndex = current.currentStageIndex + 1
                    val hasNext = nextIndex < updatedStages.size
                    val nextStage = if (hasNext) updatedStages[nextIndex] else null

                    notificationHelper.sendStepCompleteNotification(
                        completedStageName = completedStage.name,
                        nextStageName = nextStage?.name,
                        guidance = "${completedStage.name} is complete! ${completedStage.bakerTips}",
                        isProofingStep = completedStage.category in listOf(
                            TimerStageCategory.BULK_PROOF,
                            TimerStageCategory.FINAL_PROOF,
                            TimerStageCategory.AUTOLYSE,
                            TimerStageCategory.BENCH_REST
                        )
                    )

                    _stageTimersState.update { state ->
                        state.copy(
                            activeRoutine = state.activeRoutine.copy(stages = updatedStages),
                            currentStageIndex = if (hasNext) nextIndex else state.currentStageIndex,
                            isRunning = false,
                            completedAlert = completedStage
                        )
                    }
                    showFeedback("⏰ Stage complete: ${completedStage.name}!")
                    break
                } else {
                    val updatedStages = current.activeRoutine.stages.toMutableList()
                    updatedStages[current.currentStageIndex] = activeStage.copy(
                        remainingSeconds = newRemaining,
                        isRunning = true
                    )
                    _stageTimersState.update {
                        it.copy(activeRoutine = it.activeRoutine.copy(stages = updatedStages))
                    }
                }
            }
        }
    }

    // =========================================================================
    // ROOM-BACKED MULTI-STAGE BREAD MACHINE CYCLE TRACKING & ADD-INS ALARMS
    // =========================================================================

    fun startTrackedCycle(cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID) {
        viewModelScope.launch {
            val current = repository.getActiveCycleTracker()
                ?: BreadMachineCycleTrackerEntity.fromCycle(PreloadedBreadMachineCycles.WHITE_BREAD)
            val updated = current.copy(
                status = BreadMachineCycleTrackerEntity.STATUS_RUNNING,
                lastUpdatedTimestamp = System.currentTimeMillis()
            )
            repository.saveOrUpdateCycleTracker(updated)
            startTrackedCycleTicker(cycleId)
            showFeedback("▶️ Started multi-stage tracking for ${current.cycleName} (Room DB)")
            // Mirror image of the call in startBakingCycle: starting from
            // the tracker card also starts the telemetry engine (when the
            // machine preconditions hold) so the two never diverge.
            val t = _telemetry.value
            if (t.state != MachineState.RUNNING && t.isConnected && t.panLocked) {
                _telemetry.update { it.copy(state = MachineState.RUNNING) }
                startTicker()
            }
        }
    }

    fun pauseTrackedCycle(cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID) {
        trackedCycleJob?.cancel()
        trackedCycleJob = null
        viewModelScope.launch {
            repository.updateCycleStatus(cycleId, BreadMachineCycleTrackerEntity.STATUS_PAUSED)
            showFeedback("⏸️ Paused cycle tracking")
        }
    }

    fun resumeTrackedCycle(cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID) {
        viewModelScope.launch {
            repository.updateCycleStatus(cycleId, BreadMachineCycleTrackerEntity.STATUS_RUNNING)
            startTrackedCycleTicker(cycleId)
            showFeedback("▶️ Resumed cycle tracking")
        }
    }

    fun resetTrackedCycle(cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID) {
        trackedCycleJob?.cancel()
        trackedCycleJob = null
        viewModelScope.launch {
            repository.resetCycleTracker(cycleId)
            showFeedback("🔄 Reset cycle tracking to beginning (Room DB)")
        }
    }

    fun selectCycleForTracker(
        cycle: BreadMachineCycle,
        cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID
    ) {
        trackedCycleJob?.cancel()
        trackedCycleJob = null
        viewModelScope.launch {
            val existing = repository.getActiveCycleTracker()
            val customItems = existing?.addInItems
            val newEntity = BreadMachineCycleTrackerEntity.fromCycle(
                cycle = cycle,
                cycleId = cycleId,
                customAddIns = customItems
            )
            repository.saveOrUpdateCycleTracker(newEntity)
            showFeedback("Loaded ${cycle.name} into Room cycle tracker")
        }
    }

    fun skipToNextTrackedStage(cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID) {
        viewModelScope.launch {
            val current = repository.getActiveCycleTracker() ?: return@launch
            val nextIndex = current.currentStageIndex + 1
            if (nextIndex < current.stages.size) {
                var priorSecs = 0
                for (i in 0 until nextIndex) {
                    priorSecs += current.stages[i].durationMinutes * 60
                }
                val nextStage = current.stages[nextIndex]
                val updated = current.copy(
                    currentStageIndex = nextIndex,
                    stageElapsedSeconds = 0,
                    stageDurationSeconds = nextStage.durationMinutes * 60,
                    totalElapsedSeconds = priorSecs,
                    lastUpdatedTimestamp = System.currentTimeMillis()
                )
                repository.saveOrUpdateCycleTracker(updated)
                checkTrackedAddInAlert(updated)
                showFeedback("Advanced to stage: ${nextStage.title}")
            } else {
                completeTrackedCycle(current)
            }
        }
    }

    fun jumpToTrackedStage(
        stageIndex: Int,
        cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID
    ) {
        viewModelScope.launch {
            val current = repository.getActiveCycleTracker() ?: return@launch
            if (stageIndex in current.stages.indices) {
                var priorSecs = 0
                for (i in 0 until stageIndex) {
                    priorSecs += current.stages[i].durationMinutes * 60
                }
                val stage = current.stages[stageIndex]
                val updated = current.copy(
                    currentStageIndex = stageIndex,
                    stageElapsedSeconds = 0,
                    stageDurationSeconds = stage.durationMinutes * 60,
                    totalElapsedSeconds = priorSecs,
                    lastUpdatedTimestamp = System.currentTimeMillis()
                )
                repository.saveOrUpdateCycleTracker(updated)
                checkTrackedAddInAlert(updated)
                showFeedback("Jumped to stage: ${stage.title}")
            }
        }
    }

    fun setTrackedCycleSimulationSpeed(
        speed: Int,
        cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID
    ) {
        viewModelScope.launch {
            repository.updateSimulationSpeed(cycleId, speed.coerceIn(1, 60))
            showFeedback("Cycle tracking speed set to ${speed}x")
        }
    }

    fun acknowledgeAddInAlarm(cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID) {
        viewModelScope.launch {
            repository.updateAddInAlarm(cycleId, triggered = false, acknowledged = true)
            showFeedback("✓ Add-ins (raisins, nuts, seeds) added! Chime acknowledged.")
        }
    }

    fun triggerTestAddInAlarm(cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID) {
        viewModelScope.launch {
            val current = repository.getActiveCycleTracker()
                ?: BreadMachineCycleTrackerEntity.fromCycle(PreloadedBreadMachineCycles.WHITE_BREAD)
            repository.updateAddInAlarm(cycleId, triggered = true, acknowledged = false)

            if (current.addInChimeSound) {
                notificationHelper.sendIngredientAlert(
                    title = "Add-Ins Dispenser Chime: Raisins & Nuts",
                    message = "Dispenser alarm active! Add raisins, nuts, or seeds now before final proof.",
                    stageName = current.addInStageName,
                    itemsToAdd = current.addInItems
                )
            }
            showFeedback("🔔 Alarm Test: Add raisins, nuts, or seeds! Chime ringing.")
        }
    }

    fun updateAddInItems(
        items: List<String>,
        cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID
    ) {
        viewModelScope.launch {
            repository.updateAddInItems(cycleId, items)
            showFeedback("Updated add-ins list in Room database (${items.size} items)")
        }
    }

    fun toggleAddInChimeSound(
        enabled: Boolean,
        cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID
    ) {
        viewModelScope.launch {
            val current = repository.getActiveCycleTracker() ?: return@launch
            repository.updateAddInChimeSettings(cycleId, chimeSound = enabled, vibrate = current.addInVibrate)
            showFeedback(if (enabled) "🔔 Add-in audible chime enabled" else "🔕 Add-in audible chime muted")
        }
    }

    fun toggleAddInVibrate(
        enabled: Boolean,
        cycleId: String = BreadMachineCycleTrackerEntity.DEFAULT_TRACKER_ID
    ) {
        viewModelScope.launch {
            val current = repository.getActiveCycleTracker() ?: return@launch
            repository.updateAddInChimeSettings(cycleId, chimeSound = current.addInChimeSound, vibrate = enabled)
            showFeedback(if (enabled) "📳 Add-in vibration enabled" else "Add-in vibration disabled")
        }
    }

    private fun startTrackedCycleTicker(cycleId: String) {
        trackedCycleJob?.cancel()
        trackedCycleJob = viewModelScope.launch {
            while (isActive) {
                val before = repository.getActiveCycleTracker() ?: break
                if (before.status != BreadMachineCycleTrackerEntity.STATUS_RUNNING) break

                val speed = before.simulationSpeed.coerceIn(1, 60)
                val stepDelay = if (speed > 10) 250L else (1000L / speed)
                val stepDelta = if (speed > 10) (speed / 4).coerceAtLeast(1) else 1

                delay(stepDelay)

                // Re-read after the delay: the row captured before it is
                // stale, and writing progress back from it (including its
                // currentStageIndex) silently reverted any stage jump the
                // user made in the tracker stepper during the tick window.
                val current = repository.getActiveCycleTracker() ?: break
                if (current.status != BreadMachineCycleTrackerEntity.STATUS_RUNNING) break

                val newStageElapsed = current.stageElapsedSeconds + stepDelta
                val newTotalElapsed = (current.totalElapsedSeconds + stepDelta).coerceAtMost(current.totalDurationSeconds)

                // Check for add-in alarm trigger during add-in stage (e.g. Knead 2)
                if (current.currentStageIndex == current.addInStageIndex &&
                    !current.addInAlarmTriggered &&
                    !current.addInAlarmAcknowledged
                ) {
                    val triggerSecs = (current.addInMinuteMark * 60).coerceAtMost((current.stageDurationSeconds * 0.75f).toInt())
                    // The old extra `|| elapsed >= stageDuration / 2` clause
                    // fired the alarm at 50% whenever the configured mark was
                    // past halfway - triggerSecs alone is the user's setting.
                    if (newStageElapsed >= triggerSecs) {
                        repository.updateAddInAlarm(cycleId, triggered = true, acknowledged = false)
                        if (current.addInChimeSound) {
                            notificationHelper.sendIngredientAlert(
                                title = "Add-Ins Dispenser Chime: Raisins & Nuts",
                                message = "Add raisins, chopped nuts, or seeds to your dough now!",
                                stageName = current.addInStageName,
                                itemsToAdd = current.addInItems
                            )
                        }
                    }
                }

                if (newStageElapsed >= current.stageDurationSeconds) {
                    val nextIndex = current.currentStageIndex + 1
                    if (nextIndex < current.stages.size) {
                        val nextStage = current.stages[nextIndex]
                        val updated = current.copy(
                            currentStageIndex = nextIndex,
                            stageElapsedSeconds = 0,
                            stageDurationSeconds = nextStage.durationMinutes * 60,
                            totalElapsedSeconds = newTotalElapsed,
                            lastUpdatedTimestamp = System.currentTimeMillis()
                        )
                        repository.saveOrUpdateCycleTracker(updated)
                        checkTrackedAddInAlert(updated)
                    } else {
                        completeTrackedCycle(current)
                        break
                    }
                } else {
                    repository.updateCycleProgress(cycleId, current.currentStageIndex, newStageElapsed, newTotalElapsed)
                }
            }
        }
    }

    private suspend fun checkTrackedAddInAlert(entity: BreadMachineCycleTrackerEntity) {
        if (entity.currentStageIndex == entity.addInStageIndex && !entity.addInAlarmAcknowledged) {
            repository.updateAddInAlarm(entity.cycleId, triggered = true, acknowledged = false)
            if (entity.addInChimeSound) {
                notificationHelper.sendIngredientAlert(
                    title = "Add-Ins Dispenser Chime: Raisins & Nuts",
                    message = "Cycle has entered ${entity.addInStageName}. Add your raisins, walnuts, or seeds now!",
                    stageName = entity.addInStageName,
                    itemsToAdd = entity.addInItems
                )
            }
        }
    }

    private suspend fun completeTrackedCycle(entity: BreadMachineCycleTrackerEntity) {
        trackedCycleJob?.cancel()
        trackedCycleJob = null
        val completed = entity.copy(
            status = BreadMachineCycleTrackerEntity.STATUS_COMPLETED,
            stageElapsedSeconds = entity.stageDurationSeconds,
            totalElapsedSeconds = entity.totalDurationSeconds,
            lastUpdatedTimestamp = System.currentTimeMillis()
        )
        repository.saveOrUpdateCycleTracker(completed)
        notificationHelper.sendBakeCompleteNotification(entity.cycleName)
        showFeedback("🎉 Multi-stage bread machine cycle complete: ${entity.cycleName}!")
    }

    // =========================================================================
    // EASTER EGGS & FORBIDDEN CRUMB VAULT
    // =========================================================================

    fun onAppTitleTapped() {
        val now = System.currentTimeMillis()
        if (now - lastTitleTapMs > 2500L) {
            titleTapCount = 0
        }
        lastTitleTapMs = now
        titleTapCount++

        when {
            titleTapCount in 4..6 -> {
                val remaining = 7 - titleTapCount
                showFeedback("🥖 You are $remaining tap${if (remaining == 1) "" else "s"} away from becoming a Sourdough Whisperer...")
            }
            titleTapCount >= 7 -> {
                titleTapCount = 0
                easterEggManager.unlock(com.example.data.eastereggs.BakerEasterEgg.GOLDEN_CRUMB_TAPS)
                showFeedback("👑 Golden Crumb Mode & Secret Vault Unlocked!")
            }
        }
    }

    fun onFirmwareFooterTapped() {
        val now = System.currentTimeMillis()
        if (now - lastFirmwareTapMs > 2500L) {
            firmwareTapCount = 0
        }
        lastFirmwareTapMs = now
        firmwareTapCount++

        when {
            firmwareTapCount in 3..4 -> {
                val remaining = 5 - firmwareTapCount
                showFeedback("⚙️ Kneading secret firmware... $remaining more tap${if (remaining == 1) "" else "s"}!")
            }
            firmwareTapCount >= 5 -> {
                firmwareTapCount = 0
                easterEggManager.unlock(com.example.data.eastereggs.BakerEasterEgg.FIRMWARE_KNEADER)
                easterEggManager.openVault()
            }
        }
    }

    fun unlockSecretGoldRushRecipe(loadIntoMachine: Boolean = false) {
        val secretRecipe = com.example.data.eastereggs.EasterEggSecrets.SECRET_GOLD_RUSH_RECIPE
        viewModelScope.launch {
            repository.saveCustomRecipe(secretRecipe)
            easterEggManager.unlock(com.example.data.eastereggs.BakerEasterEgg.VAULT_MOTHERDOUGH)
            if (loadIntoMachine) {
                loadRecipe(secretRecipe)
            } else {
                showFeedback("📜 Unlocked & saved \"1849 Gold Rush Motherdough\" to your Room Recipe Library!")
            }
        }
    }

    fun unlockCakeJokeEasterEgg() {
        easterEggManager.unlock(com.example.data.eastereggs.BakerEasterEgg.VAULT_MOTHERDOUGH)
        showFeedback("🍰 The Brioche is a Lie — Secret Baker Badge claimed!")
    }

    fun openEasterEggVault() {
        easterEggManager.openVault()
    }

    fun closeEasterEggVault() {
        easterEggManager.closeVault()
    }

    fun dismissEasterEggBanner() {
        easterEggManager.dismissRecentlyUnlocked()
    }

    fun toggleGoldenCrumbMode(enabled: Boolean) {
        easterEggManager.toggleGoldenCrumbMode(enabled)
        showFeedback(if (enabled) "👑 Golden Crumb Crown Mode enabled!" else "Golden Crumb Crown Mode paused")
    }

    fun triggerBreadRain() {
        easterEggManager.triggerBreadRain()
    }

    fun nextBakerFortune() {
        easterEggManager.nextFortune()
    }

    // =========================================================================
    // TEMPORARY SHOPPING LIST OPERATIONS (IN-SESSION ONLY)
    // =========================================================================

    fun addIngredientsToShoppingList(recipe: BreadRecipe, selectedIngredients: List<RecipeIngredient>) {
        val addedCount = shoppingListStore.addIngredientsFromRecipe(recipe, selectedIngredients)
        if (addedCount > 0) {
            showFeedback("🛒 Added $addedCount ingredient${if (addedCount == 1) "" else "s"} from ${recipe.title} to shopping list")
        }
    }

    fun addCustomShoppingItem(name: String, amount: String) {
        if (shoppingListStore.addCustomItem(name, amount)) {
            showFeedback("🛒 Added \"${name.trim()}\" to temporary shopping list")
        }
    }

    fun toggleShoppingItemChecked(itemId: String) {
        shoppingListStore.toggleItemChecked(itemId)
    }

    fun updateShoppingItem(itemId: String, newName: String, newAmount: String) {
        shoppingListStore.updateItem(itemId, newName, newAmount)
        showFeedback("Updated item in shopping list")
    }

    fun removeShoppingItem(itemId: String) {
        shoppingListStore.removeItem(itemId)
    }

    fun setAllShoppingItemsChecked(checked: Boolean) {
        shoppingListStore.setAllChecked(checked)
    }

    fun clearCheckedShoppingItems() {
        shoppingListStore.clearChecked()
        showFeedback("Cleared checked items from temporary shopping list")
    }

    fun clearAllShoppingItems() {
        shoppingListStore.clearAll()
        showFeedback("Cleared temporary shopping list")
    }

    fun formatShoppingListText(): String = shoppingListStore.formatAsPlainText()
}
