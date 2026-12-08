package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Celebration
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.eastereggs.BakerEasterEgg
import com.example.data.eastereggs.EasterEggUiState
import com.example.ui.theme.BreadAmber
import com.example.ui.theme.BreadCrustDark
import com.example.ui.theme.BreadCrustGolden
import com.example.ui.theme.BreadWarmWheat
import com.example.ui.theme.KneadGreen
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private data class BreadParticle(
    val emoji: String,
    val startXFraction: Float,
    val speedMultiplier: Float,
    val swayAmplitudeDp: Float,
    val swayPhase: Float,
    val rotationSpeed: Float,
    val fontSizeSp: Float,
    val startDelayFraction: Float
)

/**
 * Full-screen celebratory falling bread, croissant, wheat, and sparkle confetti overlay.
 * Automatically plays whenever [burstId] changes to a non-zero timestamp.
 */
@Composable
fun BreadConfettiOverlay(
    burstId: Long,
    modifier: Modifier = Modifier
) {
    if (burstId == 0L) return

    val progress = remember(burstId) { Animatable(0f) }
    val particles = remember(burstId) {
        val emojis = listOf("🍞", "🥐", "🥖", "🥨", "🌾", "✨", "🧈", "🥯")
        val rng = Random(burstId)
        List(28) { idx ->
            BreadParticle(
                emoji = emojis[idx % emojis.size],
                startXFraction = rng.nextFloat().coerceIn(0.05f, 0.92f),
                speedMultiplier = 0.85f + rng.nextFloat() * 0.55f,
                swayAmplitudeDp = 12f + rng.nextFloat() * 22f,
                swayPhase = rng.nextFloat() * 6.28f,
                rotationSpeed = (if (rng.nextBoolean()) 1f else -1f) * (180f + rng.nextFloat() * 240f),
                fontSizeSp = 20f + rng.nextFloat() * 14f,
                startDelayFraction = rng.nextFloat() * 0.25f
            )
        }
    }

    LaunchedEffect(burstId) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 3200, easing = LinearEasing)
        )
    }

    val currentProgress = progress.value
    if (currentProgress >= 1f) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("bread_confetti_overlay")
    ) {
        val widthPx = constraints.maxWidth.toFloat()
        val heightPx = constraints.maxHeight.toFloat()

        particles.forEach { p ->
            val localT = ((currentProgress - p.startDelayFraction) / (1f - p.startDelayFraction)).coerceIn(0f, 1f)
            if (localT > 0f && localT < 1f) {
                val yPx = (-80f + (heightPx + 180f) * localT * p.speedMultiplier)
                val swayPx = sin((localT * 8f + p.swayPhase).toDouble()).toFloat() * p.swayAmplitudeDp * 2.5f
                val xPx = (widthPx * p.startXFraction + swayPx).coerceIn(0f, widthPx)
                val fadeAlpha = when {
                    localT < 0.1f -> localT / 0.1f
                    localT > 0.78f -> ((1f - localT) / 0.22f).coerceIn(0f, 1f)
                    else -> 1f
                }

                Text(
                    text = p.emoji,
                    fontSize = p.fontSizeSp.sp,
                    modifier = Modifier
                        .offset { IntOffset(xPx.roundToInt(), yPx.roundToInt()) }
                        .rotate(localT * p.rotationSpeed)
                        .alpha(fadeAlpha)
                )
            }
        }
    }
}

/**
 * Celebratory floating toast banner when a user discovers an Easter Egg.
 */
@Composable
fun EasterEggDiscoveryBanner(
    egg: BakerEasterEgg?,
    discoveredCount: Int,
    totalCount: Int,
    onOpenVault: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(egg) {
        if (egg != null) {
            delay(6500L)
            onDismiss()
        }
    }

    AnimatedVisibility(
        visible = egg != null,
        enter = slideInVertically(
            initialOffsetY = { -it },
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        ) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        egg?.let { unlocked ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .clickable { onOpenVault() }
                    .testTag("easter_egg_discovery_banner"),
                shape = RoundedCornerShape(20.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
                border = BorderStroke(1.5.dp, BreadWarmWheat),
                colors = CardDefaults.cardColors(containerColor = BreadCrustDark)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    BreadCrustDark,
                                    BreadCrustGolden.copy(alpha = 0.85f),
                                    BreadCrustDark
                                )
                            )
                        )
                        .padding(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = BreadWarmWheat.copy(alpha = 0.25f),
                            modifier = Modifier.size(48.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(text = unlocked.badgeEmoji, fontSize = 24.sp)
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "SECRET UNLOCKED ($discoveredCount/$totalCount)",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = BreadWarmWheat,
                                    letterSpacing = 0.8.sp
                                )
                            }
                            Text(
                                text = unlocked.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = unlocked.unlockMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Tap to open the Forbidden Crumb Vault →",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = BreadWarmWheat
                            )
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Dismiss Easter Egg Banner",
                                tint = Color.White.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * The Forbidden Crumb Vault: Trophy Case for discovered Easter Eggs, cryptic hints,
 * Golden Crumb Mode toggle, Bread Rain confetti launcher, and Baker's Fortune Cookie.
 */
@Composable
fun SecretBakerVaultDialog(
    state: EasterEggUiState,
    onDismiss: () -> Unit,
    onToggleGoldenMode: (Boolean) -> Unit,
    onMakeItRainBread: () -> Unit,
    onNextFortune: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .testTag("secret_baker_vault_dialog"),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
            border = BorderStroke(1.5.dp, BreadCrustGolden.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Vault Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = BreadCrustGolden.copy(alpha = 0.18f),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.EmojiEvents,
                                    contentDescription = "Secret Vault",
                                    tint = BreadCrustGolden,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Forbidden Crumb Vault",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${state.discoveredCount} of ${state.totalCount} Secret Easter Eggs Found",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = BreadCrustGolden
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_secret_vault_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close Secret Vault"
                        )
                    }
                }

                // Discovery Progress Bar
                LinearProgressIndicator(
                    progress = {
                        if (state.totalCount > 0) state.discoveredCount.toFloat() / state.totalCount.toFloat() else 0f
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = if (state.allDiscovered) KneadGreen else BreadCrustGolden,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    strokeCap = StrokeCap.Round
                )

                if (state.allDiscovered) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = KneadGreen.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, KneadGreen.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "🏆 GRAND MASTER OF THE GOLDEN CRUMB! You discovered every single Easter Egg in CrustCraft!",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Bold,
                            color = KneadGreen,
                            modifier = Modifier.padding(12.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Fun Interactive Toys: Golden Mode & Make It Rain Bread
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "👑 Golden Crumb Crown Mode",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Adorns the CrustCraft top bar with your Master Baker crown",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = state.goldenCrumbModeEnabled,
                                onCheckedChange = onToggleGoldenMode,
                                modifier = Modifier.testTag("golden_crumb_mode_switch")
                            )
                        }

                        Button(
                            onClick = onMakeItRainBread,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("make_it_rain_bread_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = BreadCrustGolden),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Celebration,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Make It Rain Croissants & Loaves! 🥐", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Baker's Fortune Cookie
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = BreadWarmWheat.copy(alpha = 0.22f),
                    border = BorderStroke(1.dp, BreadAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "🥠 Baker's Crumb Fortune",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            OutlinedButton(
                                onClick = onNextFortune,
                                modifier = Modifier.testTag("next_fortune_btn"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "New Fortune",
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Crack Another", fontSize = 12.sp)
                            }
                        }
                        Text(
                            text = "\"${state.currentFortune}\"",
                            style = MaterialTheme.typography.bodyMedium,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // All 6 Easter Egg Badges & Cryptic Hints
                Text(
                    text = "Secret Collection & Hints",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )

                BakerEasterEgg.entries.forEach { egg ->
                    val unlocked = egg.id in state.discoveredIds
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (unlocked) {
                            BreadCrustGolden.copy(alpha = 0.12f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                        },
                        border = BorderStroke(
                            1.dp,
                            if (unlocked) BreadCrustGolden.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("vault_egg_${egg.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = if (unlocked) BreadCrustGolden.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (unlocked) {
                                        Text(text = egg.badgeEmoji, fontSize = 20.sp)
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.Lock,
                                            contentDescription = "Locked Secret",
                                            tint = MaterialTheme.colorScheme.outline,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (unlocked) egg.title else "??? Locked Secret",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (unlocked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = if (unlocked) "\"${egg.flavorQuote}\"" else "Hint: ${egg.crypticHint}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontStyle = if (unlocked) FontStyle.Italic else FontStyle.Normal,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Secret shimmering discovery card shown in RecipeLibraryScreen when the user searches
 * for hidden baker keywords ("secret", "motherdough", "golden loaf", "konami", "cake", "lie").
 */
@Composable
fun SecretRecipeSearchBanner(
    searchQuery: String,
    alreadySaved: Boolean,
    onUnlockGoldRushRecipe: () -> Unit,
    onTriggerCakeJoke: () -> Unit,
    modifier: Modifier = Modifier
) {
    val normalized = searchQuery.trim().lowercase()
    val isGoldRushCode = normalized in listOf("secret", "motherdough", "golden loaf", "gold rush", "konami", "1849")
    val isCakeCode = normalized == "cake is a lie" || normalized == "the cake is a lie" || normalized == "lie"

    if (!isGoldRushCode && !isCakeCode) return

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("secret_search_easter_egg_card"),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.5.dp, BreadCrustGolden),
        colors = CardDefaults.cardColors(containerColor = BreadCrustDark)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            BreadCrustDark,
                            BreadCrustGolden.copy(alpha = 0.75f),
                            BreadCrustDark
                        )
                    )
                )
                .padding(16.dp)
        ) {
            if (isGoldRushCode) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = "Secret Recipe",
                            tint = BreadWarmWheat,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "📜 SECRET VAULT RECIPE FOUND!",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = BreadWarmWheat,
                            letterSpacing = 0.8.sp
                        )
                    }
                    Text(
                        text = "1849 Gold Rush Motherdough",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = "Heirloom honey-oat sourdough with golden raisins & toasted walnuts timed to the Knead 2 dispenser chime.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                    Button(
                        onClick = onUnlockGoldRushRecipe,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = BreadWarmWheat,
                            contentColor = BreadCrustDark
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unlock_secret_recipe_btn")
                    ) {
                        Text(
                            text = if (alreadySaved) "🍞 Load 1849 Gold Rush Loaf Into Baker" else "✨ Unlock & Save to Room Recipe Library",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "🍰 THE BRIOCHE IS A LIE!",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = BreadWarmWheat
                    )
                    Text(
                        text = "Aperture Bakery Science reminds you: only honest wild yeast and butter live inside CrustCraft. Try searching \"motherdough\" for an actual secret heirloom recipe!",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.92f)
                    )
                    OutlinedButton(
                        onClick = onTriggerCakeJoke,
                        border = BorderStroke(1.dp, BreadWarmWheat),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text("Claim Secret Baker Badge 🥚", color = BreadWarmWheat, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
