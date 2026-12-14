package com.v2ray.ang.ui.mobile.main.component

import android.os.Build
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.SubscriptionUsageInfo
import com.v2ray.ang.extension.toTrafficString
import com.v2ray.ang.handler.SubscriptionInfoParser
import com.v2ray.ang.util.Utils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val EXPIRY_DATE_PATTERN = "yyyy-MM-dd"
private const val NO_EXPIRY_SYMBOL = "\u221E"
private val CARD_BLUR_RADIUS = 22.dp
private const val FROST_ALPHA_LIGHT = 0.72f
private const val FROST_ALPHA_DARK = 0.76f
private const val FALLBACK_CARD_ALPHA = 0.94f
private const val ALPHA_FADE_START = 0.88f

/** Locale-neutral values the subscription information box renders. */
internal data class SubscriptionInfoUiModel(
    val title: String?,
    val usedBytes: Long,
    /** Traffic quota in bytes; 0 means unlimited. */
    val totalBytes: Long,
    /** Used share of the quota in 0..1; null when the quota is unlimited. */
    val trafficFraction: Float?,
    /** Expiry in epoch milliseconds; null when the subscription never expires. */
    val expireMillis: Long?,
    val expired: Boolean,
    val supportUrl: String?,
    val webPageUrl: String?,
) {
    val trafficLow: Boolean get() = trafficFraction != null && trafficFraction >= TRAFFIC_WARNING_FRACTION

    companion object {
        const val TRAFFIC_WARNING_FRACTION = 0.9f
    }
}

internal fun buildSubscriptionInfoUiModel(
    info: SubscriptionUsageInfo,
    nowMillis: Long,
): SubscriptionInfoUiModel {
    val unlimited = info.total <= 0L
    val expireMillis = info.expire.takeIf { it > 0L }?.let { it * 1000L }
    return SubscriptionInfoUiModel(
        title = info.title,
        usedBytes = info.used,
        totalBytes = if (unlimited) 0L else info.total,
        trafficFraction = if (unlimited) null else (info.used.toDouble() / info.total).toFloat().coerceIn(0f, 1f),
        expireMillis = expireMillis,
        expired = expireMillis != null && expireMillis <= nowMillis,
        supportUrl = info.supportUrl,
        webPageUrl = info.webPageUrl,
    )
}

/**
 * Tracks the scroll-driven collapsing state of the floating subscription info card so it tucks
 * smoothly under the group tab bar when scrolling down and slides back out when scrolling up.
 */
@Stable
internal class SubscriptionInfoCollapseState(
    private val scope: CoroutineScope,
) {
    /** Full measured height of the info card wrapper in pixels (0 before first layout). */
    var cardHeightPx by mutableIntStateOf(0)
        private set

    /** Extra overlap pixels so the card slides completely behind the floating group tab bar pill. */
    var extraTuckPx by mutableFloatStateOf(0f)

    /** Vertical collapse offset in pixels: 0f (expanded) down to -maxCollapsePx (hidden). */
    var heightOffsetPx by mutableFloatStateOf(0f)
        private set

    /** True when the card should fade out at the tail of its collapse under the tab bar. */
    var fadeWhileTucking by mutableStateOf(false)

    private var lastScrollDeltaY = 0f
    private var settleJob: Job? = null

    val maxCollapsePx: Float
        get() = cardHeightPx.toFloat()

    val collapseFraction: Float
        get() = if (maxCollapsePx > 0f && heightOffsetPx < 0f) {
            (-heightOffsetPx / maxCollapsePx).coerceIn(0f, 1f)
        } else {
            0f
        }

    val translationYPx: Float
        get() = if (collapseFraction == 0f) 0f else -(maxCollapsePx + extraTuckPx) * collapseFraction

    val cardAlpha: Float
        get() {
            if (!fadeWhileTucking || collapseFraction <= ALPHA_FADE_START) return 1f
            return 1f - ((collapseFraction - ALPHA_FADE_START) / (1f - ALPHA_FADE_START)).coerceIn(0f, 1f)
        }

    fun updateCardHeight(newHeightPx: Int) {
        if (newHeightPx <= 0 || newHeightPx == cardHeightPx) return
        val wasFullyHidden = maxCollapsePx > 0f && heightOffsetPx <= -maxCollapsePx
        cardHeightPx = newHeightPx
        heightOffsetPx = if (wasFullyHidden) {
            -newHeightPx.toFloat()
        } else {
            heightOffsetPx.coerceIn(-newHeightPx.toFloat(), 0f)
        }
    }

    fun onListScrolled(consumedY: Float, topScrollOffsetPx: Int?) {
        if (maxCollapsePx <= 0f || consumedY == 0f) return
        settleJob?.cancel()
        settleJob = null
        lastScrollDeltaY = consumedY
        val updated = (heightOffsetPx + consumedY).coerceIn(-maxCollapsePx, 0f)
        heightOffsetPx = if (topScrollOffsetPx != null && topScrollOffsetPx < cardHeightPx) {
            // Never collapse past the distance scrolled from item 0, avoiding an empty top gap.
            maxOf(updated, -topScrollOffsetPx.toFloat())
        } else {
            updated
        }
    }

    internal fun resolveFlingTarget(velocityY: Float, topScrollOffsetPx: Int?): Float {
        if (maxCollapsePx <= 0f) return 0f
        if (topScrollOffsetPx != null && topScrollOffsetPx < cardHeightPx) {
            return 0f
        }
        return when {
            velocityY > FLING_VELOCITY_THRESHOLD -> 0f
            velocityY < -FLING_VELOCITY_THRESHOLD -> -maxCollapsePx
            lastScrollDeltaY > 0f -> if (collapseFraction < REVEAL_SNAP_THRESHOLD) 0f else -maxCollapsePx
            else -> if (collapseFraction > HIDE_SNAP_THRESHOLD) -maxCollapsePx else 0f
        }
    }

    fun onFlingFinished(velocityY: Float, topScrollOffsetPx: Int?) {
        if (maxCollapsePx <= 0f) return
        val isPartiallyCollapsed = heightOffsetPx < 0f && heightOffsetPx > -maxCollapsePx
        val isHiddenAtTop = heightOffsetPx < 0f && topScrollOffsetPx != null && topScrollOffsetPx < cardHeightPx
        if (!isPartiallyCollapsed && !isHiddenAtTop) return
        animateTo(resolveFlingTarget(velocityY, topScrollOffsetPx))
    }

    fun ensureExpandedAtTop() {
        if (maxCollapsePx <= 0f || heightOffsetPx >= 0f) return
        animateTo(0f)
    }

    private fun animateTo(target: Float) {
        settleJob?.cancel()
        if (heightOffsetPx == target) return
        settleJob = scope.launch {
            animate(
                initialValue = heightOffsetPx,
                targetValue = target,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow)
            ) { value, _ ->
                heightOffsetPx = value
            }
        }
    }

    private companion object {
        const val FLING_VELOCITY_THRESHOLD = 250f
        const val HIDE_SNAP_THRESHOLD = 0.20f
        const val REVEAL_SNAP_THRESHOLD = 0.85f
    }
}

/**
 * Floating frosted-glass box over a subscription group showing account information published by
 * the panel: traffic, expiry date and shortcuts (support link, panel page, update).
 */
@Composable
internal fun SubscriptionInfoCard(
    info: SubscriptionUsageInfo,
    fallbackTitle: String,
    onOpenLink: (String) -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    backdropLayer: GraphicsLayer? = null,
    backdropColor: Color = MaterialTheme.colorScheme.background,
    cardOriginInBackdrop: () -> Offset = { Offset.Zero },
    backdropInvalidator: () -> Unit = {},
    translationYPx: () -> Float = { 0f },
    cardAlpha: () -> Float = { 1f },
    onCardSlotPlaced: (LayoutCoordinates) -> Unit = {},
) {
    val model = remember(info) { buildSubscriptionInfoUiModel(info, System.currentTimeMillis()) }
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val cardShape = MaterialTheme.shapes.medium
    val blurEnabled = backdropLayer != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val matteAlpha = when {
        !blurEnabled -> FALLBACK_CARD_ALPHA
        isDark -> FROST_ALPHA_DARK
        else -> FROST_ALPHA_LIGHT
    }
    val matteTintColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = matteAlpha)
    val borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (isDark) 0.55f else 0.65f)

    // Keep onCardSlotPlaced on the un-translated outer wrapper so cardOriginInBackdrop never double-counts translationY.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .onPlaced(onCardSlotPlaced)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    translationY = translationYPx()
                    alpha = cardAlpha()
                }
                // Intercept taps so clicking non-button areas does not select a server behind the card,
                // while still allowing horizontal pager swipes on ancestor layouts.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Final)
                        }
                    }
                },
            shape = cardShape,
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(0.75.dp, borderColor),
        ) {
            Box(Modifier.clip(cardShape)) {
                if (blurEnabled) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .blur(
                                radius = CARD_BLUR_RADIUS,
                                edgeTreatment = BlurredEdgeTreatment.Rectangle
                            )
                            .drawBehind {
                                backdropInvalidator()
                                if (cardAlpha() <= 0f) return@drawBehind
                                drawRect(backdropColor)
                                if (backdropLayer.size.width > 0 && backdropLayer.size.height > 0) {
                                    val origin = cardOriginInBackdrop()
                                    translate(left = -origin.x, top = -origin.y) {
                                        drawLayer(backdropLayer)
                                    }
                                }
                            }
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(matteTintColor)
                )
                Column(Modifier.padding(start = 16.dp, end = 8.dp, top = 2.dp, bottom = 10.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = model.title ?: fallbackTitle,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        model.supportUrl?.let { url ->
                            CardIconButton(
                                iconRes = if (SubscriptionInfoParser.isTelegramLink(url)) {
                                    R.drawable.ic_telegram_24dp
                                } else {
                                    R.drawable.ic_feedback_24dp
                                },
                                contentDescription = stringResource(R.string.sub_info_open_support),
                                onClick = { onOpenLink(url) },
                            )
                        }
                        model.webPageUrl?.let { url ->
                            CardIconButton(
                                iconRes = R.drawable.ic_about_24dp,
                                contentDescription = stringResource(R.string.sub_info_open_page),
                                onClick = { onOpenLink(url) },
                            )
                        }
                        CardIconButton(
                            iconRes = R.drawable.ic_refresh_24dp,
                            contentDescription = stringResource(R.string.title_sub_update),
                            onClick = onRefresh,
                        )
                    }
                    StatsRow(model)
                    model.trafficFraction?.let { fraction ->
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = if (model.trafficLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CardIconButton(iconRes: Int, contentDescription: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(painterResource(iconRes), contentDescription, Modifier.size(20.dp))
    }
}

@Composable
private fun StatsRow(model: SubscriptionInfoUiModel) {
    // Figures and the slash between them always read left to right, also in right-to-left languages;
    // otherwise the bidi algorithm swaps "used / total" around the slash.
    val figuresStyle = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr)
    val totalText = if (model.totalBytes > 0L) {
        model.totalBytes.toTrafficString()
    } else {
        stringResource(R.string.sub_info_unlimited)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            text = stringResource(R.string.sub_info_traffic, model.usedBytes.toTrafficString(), totalText),
            modifier = Modifier.weight(1f, fill = false),
            style = figuresStyle,
            color = if (model.trafficLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(8.dp))
        Text(
            // No expiry date means the subscription never expires.
            text = model.expireMillis?.let { Utils.formatTimestamp(it, EXPIRY_DATE_PATTERN) } ?: NO_EXPIRY_SYMBOL,
            style = figuresStyle,
            color = if (model.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}
