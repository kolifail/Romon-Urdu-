package com.romanurdu.screentranslator.ui.overlay

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LayersClear
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.romanurdu.screentranslator.translation.TranslatedBlock
import kotlin.math.roundToInt

data class OverlayUiState(
    val isTranslating: Boolean = false,
    val showQuickMenu: Boolean = false,
    val translatedBlocks: List<TranslatedBlock> = emptyList(),
    val statusMessage: String? = null,
    val useFallbackCard: Boolean = false,
    val bubbleOnRightEdge: Boolean = true,
    val screenWidthPx: Int = 1080,
    val screenHeightPx: Int = 2400
)

@Composable
fun FloatingBubbleOverlay(
    state: OverlayUiState,
    onTapBubble: () -> Unit,
    onLongPressBubble: () -> Unit,
    onDragDelta: (dx: Float, dy: Float) -> Unit,
    onDragEnd: () -> Unit,
    onMenuTranslateClick: () -> Unit,
    onMenuClearClick: () -> Unit,
    onDismissStatus: () -> Unit
) {
    val hasActiveOverlay = state.translatedBlocks.isNotEmpty()
    val horizontalAlignment = if (state.bubbleOnRightEdge) Alignment.End else Alignment.Start

    Column(
        horizontalAlignment = horizontalAlignment,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.bubbleOnRightEdge && state.isTranslating) {
                TranslatingIndicatorPill()
            }

            // Floating draggable bubble
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(56.dp)
                    .shadow(10.dp, CircleShape)
                    .clip(CircleShape)
                    .background(
                        brush = if (hasActiveOverlay) {
                            Brush.linearGradient(
                                listOf(Color(0xFF0F766E), Color(0xFF14B8A6))
                            )
                        } else {
                            Brush.linearGradient(
                                listOf(Color(0xFF064E3B), Color(0xFF047857))
                            )
                        }
                    )
                    .border(
                        width = 1.5.dp,
                        color = Color.White.copy(alpha = 0.85f),
                        shape = CircleShape
                    )
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onTap = { onTapBubble() },
                            onLongPress = { onLongPressBubble() }
                        )
                    }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDrag = { change, dragAmount ->
                                change.consume()
                                onDragDelta(dragAmount.x, dragAmount.y)
                            },
                            onDragEnd = { onDragEnd() },
                            onDragCancel = { onDragEnd() }
                        )
                    }
            ) {
                if (state.isTranslating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(26.dp),
                        color = Color.White,
                        strokeWidth = 2.5.dp
                    )
                } else if (hasActiveOverlay) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Clear Roman Urdu overlay",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Translate,
                        contentDescription = "Translate screen to Roman Urdu",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }

            if (!state.bubbleOnRightEdge && state.isTranslating) {
                TranslatingIndicatorPill()
            }
        }

        if (state.showQuickMenu) {
            BubbleQuickMenu(
                onTranslateClick = onMenuTranslateClick,
                onClearClick = onMenuClearClick
            )
        }

        if (state.statusMessage != null) {
            FloatingStatusCard(
                message = state.statusMessage,
                onDismiss = onDismissStatus
            )
        }

        if (state.useFallbackCard && state.translatedBlocks.isNotEmpty()) {
            FallbackResultCard(
                blocks = state.translatedBlocks,
                onDismiss = onMenuClearClick
            )
        }
    }
}

@Composable
private fun TranslatingIndicatorPill() {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xEA0F172A),
        border = BorderStroke(1.dp, Color(0xFF14B8A6).copy(alpha = 0.6f)),
        shadowElevation = 6.dp
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(14.dp),
                color = Color(0xFF2DD4BF),
                strokeWidth = 2.dp
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Translating...",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

@Composable
private fun BubbleQuickMenu(
    onTranslateClick: () -> Unit,
    onClearClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xF2111827),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 10.dp
    ) {
        Column(modifier = Modifier.width(172.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clickable(onClick = onTranslateClick)
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Translate,
                    contentDescription = null,
                    tint = Color(0xFF2DD4BF),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Translate Screen",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }

            Box(
                modifier = Modifier
                    .width(172.dp)
                    .background(Color.White.copy(alpha = 0.08f))
                    .padding(vertical = 0.5.dp)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clickable(onClick = onClearClick)
                    .padding(horizontal = 14.dp, vertical = 11.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LayersClear,
                    contentDescription = null,
                    tint = Color(0xFFFCA5A5),
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Clear Overlay",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun FloatingStatusCard(
    message: String,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color(0xF0111827),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        shadowElevation = 8.dp,
        modifier = Modifier
            .widthIn(max = 240.dp)
            .clickable(onClick = onDismiss)
    ) {
        Text(
            text = message,
            color = Color(0xFFF8FAFC),
            fontSize = 12.sp,
            lineHeight = 16.sp,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun FallbackResultCard(
    blocks: List<TranslatedBlock>,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xEB0B1312),
        border = BorderStroke(1.dp, Color(0xFF14B8A6).copy(alpha = 0.55f)),
        shadowElevation = 12.dp,
        modifier = Modifier
            .widthIn(min = 210.dp, max = 285.dp)
            .heightIn(max = 320.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.widthIn(min = 186.dp, max = 260.dp)
            ) {
                Text(
                    text = "Roman Urdu",
                    color = Color(0xFF5EEAD4),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear",
                    tint = Color.White.copy(alpha = 0.8f),
                    modifier = Modifier
                        .size(18.dp)
                        .clickable(onClick = onDismiss)
                )
            }
            Spacer(modifier = Modifier.size(6.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {
                blocks.forEach { block ->
                    Text(
                        text = block.romanUrduText,
                        color = Color.White,
                        fontSize = 13.sp,
                        lineHeight = 18.sp
                    )
                }
            }
        }
    }
}

@Composable
fun BoundingBoxTranslationOverlay(
    blocks: List<TranslatedBlock>,
    screenWidthPx: Int,
    screenHeightPx: Int,
    onDismissOverlay: () -> Unit
) {
    val density = LocalDensity.current
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onDismissOverlay
            )
    ) {
        blocks.forEach { block ->
            val box = block.boundingBox
            val clampedLeft = box.left.coerceIn(8, (screenWidthPx - 120).coerceAtLeast(8))
            val clampedTop = box.top.coerceIn(8, (screenHeightPx - 60).coerceAtLeast(8))
            val availableWidthPx = (screenWidthPx - clampedLeft - 12).coerceAtLeast(100)

            val boxWidthDp = with(density) {
                box.width().coerceAtLeast(64).coerceAtMost(availableWidthPx).toDp()
            }
            val maxWidthDp = with(density) { availableWidthPx.toDp() }
            val minHeightDp = with(density) { box.height().coerceAtLeast(28).toDp() }

            val estimatedSp = with(density) {
                (box.height().toDp().value * 0.42f).coerceIn(11.5f, 16.5f)
            }

            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .offset { IntOffset(clampedLeft, clampedTop) }
                    .widthIn(min = boxWidthDp, max = maxWidthDp)
                    .heightIn(min = minHeightDp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color(0xB8091210))
                    .border(
                        width = 0.75.dp,
                        color = Color(0xFF2DD4BF).copy(alpha = 0.5f),
                        shape = RoundedCornerShape(6.dp)
                    )
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = block.romanUrduText,
                    color = Color(0xFFF8FAFC),
                    fontSize = estimatedSp.sp,
                    lineHeight = (estimatedSp + 3.5f).sp,
                    fontWeight = FontWeight.Medium,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 6
                )
            }
        }
    }
}
