package ai.voxnexus.mt.demo.ui.components

import ai.voxnexus.mt.demo.R
import ai.voxnexus.mt.demo.ui.theme.LocalVox
import ai.voxnexus.mt.demo.ui.theme.VoxDimens
import ai.voxnexus.mt.demo.ui.theme.VoxType
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

/**
 * The speak button: press and hold to speak, release to translate. [onStart] fires when the finger goes down and
 * [onEnd] when it comes up or the gesture is taken away (a scroll, the screen going away), so every start has an
 * end. [supported] false draws it as a secondary button, for a source language without a speech model. Screen
 * readers get two actions instead of the hold.
 */
@Composable
fun VoxHoldButton(
    label: String,
    tag: String,
    listening: Boolean,
    level: Float,
    supported: Boolean,
    enabled: Boolean,
    startAction: String,
    stopAction: String,
    onStart: () -> Unit,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalVox.current
    val haptics = LocalHapticFeedback.current
    val start by rememberUpdatedState(onStart)
    val end by rememberUpdatedState(onEnd)
    val isEnabled by rememberUpdatedState(enabled)
    val isSupported by rememberUpdatedState(supported)
    val shape = RoundedCornerShape(VoxDimens.buttonRadius)
    val fill = when {
        !enabled -> c.stone
        !supported -> c.card
        listening -> c.primary.copy(alpha = 0.85f)
        else -> c.primary
    }
    val content = when {
        !enabled -> c.muted
        !supported -> c.primaryText
        else -> c.onPrimary
    }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = VoxDimens.primaryButton)
            .clip(shape)
            .background(fill)
            .then(if (enabled && !supported) Modifier.border(VoxDimens.hairline, c.primaryText, shape) else Modifier)
            // keyed on nothing: a change of state during a hold must not cut the gesture and lose its end
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    if (!isEnabled) return@detectTapGestures
                    if (isSupported) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    start()
                    try {
                        tryAwaitRelease()
                    } finally {
                        end()
                    }
                })
            }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (!enabled) disabled()
                customActions = listOf(
                    CustomAccessibilityAction(startAction) { start(); true },
                    CustomAccessibilityAction(stopAction) { end(); true },
                )
            }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (listening) {
                LevelBars(level, content)
            } else {
                Icon(painterResource(R.drawable.ic_mic), null, Modifier.size(20.dp), tint = content)
            }
            Spacer(Modifier.width(10.dp))
            Text(label, style = VoxType.button, color = content)
        }
    }
}

private val BAR_WEIGHTS = listOf(0.55f, 0.85f, 1f, 0.75f, 0.5f)

/** Five bars that follow the input level (0..1). */
@Composable
private fun LevelBars(level: Float, color: Color) {
    val shown by animateFloatAsState(level, tween(80), label = "level")
    Row(Modifier.height(20.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        for (w in BAR_WEIGHTS) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(4.dp + 16.dp * (shown * w).coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(2.dp))
                    .background(color),
            )
        }
    }
}

/**
 * A small button inside a card (48 dp touch target, 36 dp drawn) on the soft malachite tint, so that it does not
 * compete with the speak button below; darker while pressed.
 */
@Composable
fun VoxCompactButton(text: String, tag: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val c = LocalVox.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill = when {
        !enabled -> c.stone
        pressed -> c.primary.copy(alpha = 0.25f)
        else -> c.soft
    }
    Box(
        modifier
            .heightIn(min = VoxDimens.touch)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(VoxDimens.buttonRadius))
                .background(fill)
                .padding(horizontal = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(text, style = VoxType.button, color = if (enabled) c.primaryText else c.muted)
        }
    }
}

/** A dialog on a card: serif title, a body, a quiet dismiss action and an outlined confirm action. */
@Composable
fun VoxDialog(
    title: String,
    tag: String,
    confirm: String,
    onConfirm: () -> Unit,
    dismiss: String,
    onDismiss: () -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    val c = LocalVox.current
    Dialog(onDismissRequest = onDismiss) {
        VoxCard(Modifier.fillMaxWidth().testTag(tag)) {
            Text(title, style = VoxType.header, color = c.ink)
            Spacer(Modifier.height(12.dp))
            Column(content = body)
            Spacer(Modifier.height(20.dp))
            // a long confirm label goes below the dismiss button instead of wrapping inside its border
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .heightIn(min = VoxDimens.touch)
                        .clip(RoundedCornerShape(VoxDimens.buttonRadius))
                        .clickable(role = Role.Button, onClick = onDismiss)
                        .padding(horizontal = 12.dp)
                        .testTag("$tag.dismiss"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(dismiss, style = VoxType.button, color = c.muted)
                }
                VoxSecondaryButton(confirm, "$tag.confirm", onClick = onConfirm)
            }
        }
    }
}
