@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.alananasss.kittytune.ui.profile

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.alananasss.kittytune.core.str
import com.alananasss.kittytune.data.translation.TranslationOutcome
import com.alananasss.kittytune.data.translation.TranslationProvider
import com.alananasss.kittytune.data.translation.TranslationSettings
import com.alananasss.kittytune.data.translation.TranslationStep
import com.alananasss.kittytune.data.translation.Translator
import com.alananasss.kittytune.ui.common.HapticKind
import com.alananasss.kittytune.ui.common.ExpressiveConnectedButtonGroup
import com.alananasss.kittytune.ui.common.SettingsGroupTitle
import com.alananasss.kittytune.ui.common.SettingsSwitch
import com.alananasss.kittytune.ui.common.hapticAction
import com.alananasss.kittytune.ui.common.rememberAppHaptics
import com.alananasss.kittytune.ui.common.settingHighlight
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableColumn

/** How the test of one service stands. */
private sealed interface StepTest {
    data object Running : StepTest
    data class Finished(val outcome: TranslationOutcome) : StepTest
}

/**
 * The automatic choice: one service or several, and under it the services in the order they are asked. The handle moves one, its switch
 * leaves it out, and pressing it shows the rest: its key or model, the arrows, and taking it off the list.
 */
@Composable
internal fun TranslationAutomaticSection(
    automatic: Boolean,
    steps: List<TranslationStep>,
    language: String,
    onOpen: (TranslationDialog, TranslationProvider?) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        SettingsGroupTitle(str("translation_group_service"))
        ModePicker(automatic)
        AnimatedVisibility(
            automatic,
            enter = expandVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeIn(MaterialTheme.motionScheme.defaultEffectsSpec()),
            exit = shrinkVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) + fadeOut(MaterialTheme.motionScheme.fastEffectsSpec()),
        ) {
            ServiceList(steps, language, onOpen)
        }
    }
}

/** One service or several: two halves of one control, the chosen one round and the other square. */
@Composable
private fun ModePicker(automatic: Boolean) {
    val motion = MaterialTheme.motionScheme
    Column(Modifier.settingHighlight("translation_smart", RoundedCornerShape(24.dp))) {
        ExpressiveConnectedButtonGroup(
            options = listOf(false, true),
            selectedOption = automatic,
            onOptionSelected = { if (it != automatic) TranslationSettings.setAutomatic(it) },
            fillMaxWidth = true,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 16.dp),
            uncheckedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            labelProvider = { isAutomatic ->
                Text(
                    str(if (isAutomatic) "translation_smart_short" else "translation_smart_single"),
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                )
            },
        )
        AnimatedContent(
            automatic,
            transitionSpec = { fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec()) },
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 12.dp),
        ) { isAutomatic ->
            Text(
                if (isAutomatic) "${str("translation_smart_sub")} ${str("translation_smart_hint")}" else str("translation_smart_single_sub"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ServiceList(steps: List<TranslationStep>, language: String, onOpen: (TranslationDialog, TranslationProvider?) -> Unit) {
    var expandedId by remember { mutableStateOf<String?>(null) }
    // A result is about the settings it was made with, whatever the order.
    val tests = remember(steps.map { it.config }.toSet(), language) { mutableStateMapOf<String, StepTest>() }
    val scope = rememberCoroutineScope()
    val haptics = rememberAppHaptics()
    val firstUsed = steps.firstOrNull { it.isUsed }
    val usedCount = steps.count { it.isUsed }

    fun move(from: Int, to: Int) {
        if (from == to || from !in steps.indices || to !in steps.indices) return
        TranslationSettings.setSteps(steps.toMutableList().apply { add(to, removeAt(from)) })
    }

    Column {
        ReorderableColumn(
            list = steps,
            onSettle = ::move,
            onMove = { haptics.perform(HapticKind.MICRO) },
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        ) { index, step, isDragging ->
            key(step.provider.id) {
                ReorderableItem {
                    // The last one that works stays: with none left, the switch above is what turns translation back over.
                    val isLast = step.isUsed && usedCount == 1
                    ServiceRow(
                        step = step,
                        index = index,
                        count = steps.size,
                        isFirstUsed = step == firstUsed,
                        isDragging = isDragging,
                        expanded = expandedId == step.provider.id && !isDragging,
                        test = tests[step.provider.id],
                        handle = Modifier.draggableHandle(
                            onDragStarted = { haptics.perform(HapticKind.STRONG) },
                            onDragStopped = { haptics.perform(HapticKind.LIGHT) },
                        ),
                        onExpand = { expandedId = step.provider.id.takeIf { it != expandedId } },
                        onEnable = if (isLast) null else { on -> TranslationSettings.setStepEnabled(step.provider.id, on) },
                        onMove = { by -> move(index, index + by) },
                        onRemove = if (isLast || steps.size == 1) null else { -> TranslationSettings.removeStep(step.provider.id) },
                        onOpen = { onOpen(it, step.provider) },
                    )
                }
            }
        }
        FlowRow(
            Modifier.fillMaxWidth().padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ActionButton(Icons.Rounded.Add, str("translation_smart_add"), enabled = steps.size < TranslationProvider.all.size) { onOpen(TranslationDialog.ADD, null) }
            ActionButton(
                Icons.Rounded.NetworkCheck, str("translation_smart_test"),
                enabled = usedCount > 0 && tests.values.none { it is StepTest.Running },
                modifier = Modifier.settingHighlight("translation_test", CircleShape),
            ) {
                steps.filter { it.isUsed }.forEach { step ->
                    tests[step.provider.id] = StepTest.Running
                    scope.launch { tests[step.provider.id] = StepTest.Finished(Translator.test(language, step.config)) }
                }
            }
            TextButton(onClick = hapticAction(HapticKind.CONFIRM) { TranslationSettings.resetSteps() }, shapes = ButtonDefaults.shapes()) {
                Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(str("translation_smart_reset"))
            }
        }
    }
}

@Composable
private fun ServiceRow(
    step: TranslationStep,
    index: Int,
    count: Int,
    isFirstUsed: Boolean,
    isDragging: Boolean,
    expanded: Boolean,
    test: StepTest?,
    handle: Modifier,
    onExpand: () -> Unit,
    /** Null when it cannot be switched off. */
    onEnable: ((Boolean) -> Unit)?,
    onMove: (Int) -> Unit,
    onRemove: (() -> Unit)?,
    onOpen: (TranslationDialog) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val provider = step.provider
    // The ends of the list are round, and the one picked up or opened comes loose from it.
    val loose = isDragging || expanded
    val top by animateDpAsState(if (loose || index == 0) 24.dp else 6.dp, motion.fastSpatialSpec())
    val bottom by animateDpAsState(if (loose || index == count - 1) 24.dp else 6.dp, motion.fastSpatialSpec())
    val lift by animateDpAsState(if (isDragging) 8.dp else 0.dp, motion.fastSpatialSpec())
    val scale by animateFloatAsState(if (isDragging) 1.02f else 1f, motion.fastSpatialSpec())
    val container by animateColorAsState(if (isDragging) scheme.tertiaryContainer else scheme.surfaceContainerHigh, motion.fastEffectsSpec())
    val content by animateColorAsState(if (isDragging) scheme.onTertiaryContainer else scheme.onSurface, motion.fastEffectsSpec())
    val presence by animateFloatAsState(if (step.enabled) 1f else 0.5f, motion.fastEffectsSpec())

    Surface(
        onClick = hapticAction(HapticKind.LIGHT, onExpand),
        // A spring can overshoot, and a corner cannot be negative.
        shape = RoundedCornerShape(top.coerceAtLeast(0.dp), top.coerceAtLeast(0.dp), bottom.coerceAtLeast(0.dp), bottom.coerceAtLeast(0.dp)),
        color = container,
        contentColor = content,
        shadowElevation = lift.coerceAtLeast(0.dp),
        modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = scale; scaleY = scale },
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 76.dp).padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f).alpha(presence), verticalAlignment = Alignment.CenterVertically) {
                    RankBadge(index, isFirstUsed, test)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f).animateContentSize(motion.fastSpatialSpec())) {
                        Text(provider.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        val failure = (test as? StepTest.Finished)?.outcome?.failure
                        val isProblem = step.enabled && (failure != null || !step.config.isReady)
                        Text(
                            when {
                                !step.enabled -> str("translation_smart_off")
                                !step.config.isReady -> str(if (provider.editableEndpoint) "translation_smart_no_address" else "translation_smart_no_key")
                                test is StepTest.Running -> str("translation_test_running")
                                failure != null -> str(failure.messageKey, provider.label)
                                test is StepTest.Finished -> str("translation_test_ok", test.outcome.lines.values.firstOrNull().orEmpty())
                                isFirstUsed -> str("translation_smart_first")
                                else -> str("translation_smart_next")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                isDragging -> content
                                isProblem -> scheme.error
                                else -> scheme.onSurfaceVariant
                            },
                        )
                    }
                }
                Spacer(Modifier.width(10.dp))
                SettingsSwitch(checked = step.enabled, onCheckedChange = onEnable)
                IconButton(onClick = {}, shapes = IconButtonDefaults.shapes(), modifier = handle) {
                    Icon(Icons.Rounded.DragIndicator, contentDescription = str("action_reorder"))
                }
            }
            AnimatedVisibility(
                expanded,
                enter = expandVertically(motion.fastSpatialSpec()) + fadeIn(motion.defaultEffectsSpec()),
                exit = shrinkVertically(motion.fastSpatialSpec()) + fadeOut(motion.fastEffectsSpec()),
            ) {
                FlowRow(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (provider.supportsSignIn) ActionButton(Icons.Rounded.Login, str("translation_signin_confirm")) { onOpen(TranslationDialog.SIGN_IN) }
                    if (provider.editableEndpoint) ActionButton(Icons.Rounded.Dns, str("translation_endpoint")) { onOpen(TranslationDialog.ENDPOINT) }
                    if (provider.takesKey) ActionButton(Icons.Rounded.Key, str("translation_key")) { onOpen(TranslationDialog.KEY) }
                    if (provider.isAi) ActionButton(Icons.Rounded.Memory, str("translation_model")) { onOpen(TranslationDialog.MODEL) }
                    ActionButton(Icons.Rounded.ArrowUpward, str("translation_smart_up"), enabled = index > 0) { onMove(-1) }
                    ActionButton(Icons.Rounded.ArrowDownward, str("translation_smart_down"), enabled = index < count - 1) { onMove(1) }
                    ActionButton(Icons.Rounded.DeleteOutline, str("translation_key_remove"), enabled = onRemove != null) { onRemove?.invoke() }
                }
            }
        }
    }
}

/** The place in the order, which the outcome of a test takes over for a while. */
@Composable
private fun RankBadge(index: Int, isFirst: Boolean, test: StepTest?) {
    val scheme = MaterialTheme.colorScheme
    val failed = test is StepTest.Finished && test.outcome.failure != null
    val container by animateColorAsState(
        when {
            failed -> scheme.errorContainer
            test is StepTest.Finished -> scheme.tertiaryContainer
            isFirst -> scheme.primary
            else -> scheme.secondaryContainer
        },
        MaterialTheme.motionScheme.defaultEffectsSpec(),
    )
    val content = when {
        failed -> scheme.onErrorContainer
        test is StepTest.Finished -> scheme.onTertiaryContainer
        isFirst -> scheme.onPrimary
        else -> scheme.onSecondaryContainer
    }
    val shape = when {
        failed -> MaterialShapes.SoftBurst
        test is StepTest.Finished -> MaterialShapes.Clover4Leaf
        isFirst -> MaterialShapes.Cookie9Sided
        else -> MaterialShapes.Cookie4Sided
    }
    Box(Modifier.size(42.dp).background(container, shape.toShape()), contentAlignment = Alignment.Center) {
        when (test) {
            is StepTest.Running -> LoadingIndicator(Modifier.size(30.dp), color = content)
            is StepTest.Finished -> Icon(if (failed) Icons.Rounded.PriorityHigh else Icons.Rounded.Check, contentDescription = null, tint = content, modifier = Modifier.size(22.dp))
            null -> Text("${index + 1}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = content)
        }
    }
}

@Composable
private fun ActionButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    FilledTonalButton(onClick = hapticAction(HapticKind.UI, onClick), shapes = ButtonDefaults.shapes(), enabled = enabled, modifier = modifier, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}
