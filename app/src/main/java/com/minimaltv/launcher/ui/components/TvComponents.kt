package com.minimaltv.launcher.ui.components

import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SettingsInputHdmi
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Glow
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.minimaltv.launcher.R
import com.minimaltv.launcher.data.model.AppItem
import com.minimaltv.launcher.data.model.NativeRecommendation
import com.minimaltv.launcher.data.model.TmdbRecommendation
import com.minimaltv.launcher.ui.LauncherTab
import com.minimaltv.launcher.ui.theme.LocalReducedMotion
import com.minimaltv.launcher.ui.theme.MinimalColors
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Rastrea por conteo de nodos adjuntos si un FocusRequester tiene al menos un nodo activo
 * en el árbol de Compose. Evita devolver un FocusRequester sin inicializar desde focusRestorer
 * o focusProperties cuando el primer ítem salió de composición (fila desplazada), la lista
 * está vacía o el elemento aún no se adjuntó.
 */
internal class AttachedFocusRequesterState {
    var attachedNodeCount: Int = 0
        private set

    val isAttached: Boolean
        get() = attachedNodeCount > 0

    fun onNodeAttached() {
        attachedNodeCount += 1
    }

    fun onNodeDetached() {
        attachedNodeCount = (attachedNodeCount - 1).coerceAtLeast(0)
    }

    fun resolveOrDefault(
        requester: FocusRequester,
        defaultRequester: FocusRequester = FocusRequester.Default
    ): FocusRequester = if (isAttached) requester else defaultRequester
}

private class TrackFocusAttachmentNode(
    var state: AttachedFocusRequesterState
) : Modifier.Node() {
    override fun onAttach() {
        state.onNodeAttached()
    }

    override fun onDetach() {
        state.onNodeDetached()
    }
}

private data class TrackFocusAttachmentElement(
    val state: AttachedFocusRequesterState
) : ModifierNodeElement<TrackFocusAttachmentNode>() {
    override fun create(): TrackFocusAttachmentNode = TrackFocusAttachmentNode(state)

    override fun update(node: TrackFocusAttachmentNode) {
        if (node.state !== state) {
            if (node.isAttached) {
                node.state.onNodeDetached()
                node.state = state
                node.state.onNodeAttached()
            } else {
                node.state = state
            }
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "trackFocusAttachment"
    }
}

/**
 * Orden intencional: focusRequester primero y el rastreador después.
 * En Compose, attach() corre de izquierda a derecha y detach() de derecha a izquierda,
 * garantizando que mientras attachmentState.isAttached sea true el FocusRequester ya tiene
 * al menos un nodo adjunto.
 */
internal fun Modifier.attachFocusRequester(
    requester: FocusRequester,
    attachmentState: AttachedFocusRequesterState
): Modifier = this
    .focusRequester(requester)
    .then(TrackFocusAttachmentElement(attachmentState))

/**
 * Fila horizontal TV con memoria de foco (focusRestorer) inspirada en tv-launcher y tvhome:
 * al bajar a otra fila y volver a subir con el D-Pad, recupera exactamente la tarjeta enfocada
 * previamente en vez de reiniciar al índice 0. Si la restauración falla y el primer ítem no
 * está adjunto (p. ej. fila desplazada o lista vacía), devuelve FocusRequester.Default para
 * que Compose resuelva un destino visible sin lanzar IllegalStateException.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvFocusRow(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 40.dp, vertical = 10.dp),
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(16.dp),
    content: LazyListScope.(firstItemModifier: Modifier) -> Unit
) {
    val firstItemFocus = remember { FocusRequester() }
    val firstItemAttachment = remember { AttachedFocusRequesterState() }
    val firstItemModifier = remember(firstItemFocus, firstItemAttachment) {
        Modifier.attachFocusRequester(firstItemFocus, firstItemAttachment)
    }
    LazyRow(
        contentPadding = contentPadding,
        horizontalArrangement = horizontalArrangement,
        modifier = modifier
            .fillMaxWidth()
            .focusRestorer { firstItemAttachment.resolveOrDefault(firstItemFocus) }
    ) {
        content(firstItemModifier)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TopNavBar(
    activeTab: LauncherTab,
    onSelectTab: (LauncherTab) -> Unit,
    onOpenSystemSettings: () -> Unit,
    homeTabFocusRequester: FocusRequester? = null,
    onBarFocusGained: () -> Unit = {}
) {
    var timeText by remember { mutableStateOf(formatNow()) }
    LaunchedEffect(Unit) {
        while (true) {
            timeText = formatNow()
            delay(15_000L)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { if (it.hasFocus) onBarFocusGained() }
            .padding(horizontal = 32.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Marca discreta + navegación principal con memoria de foco en la pestaña activa
        val activeTabRequester = remember { FocusRequester() }
        val activeTabAttachment = remember { AttachedFocusRequesterState() }
        val activeTabModifier = remember(activeTabRequester, activeTabAttachment) {
            Modifier.attachFocusRequester(activeTabRequester, activeTabAttachment)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.focusRestorer { activeTabAttachment.resolveOrDefault(activeTabRequester) }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(end = 10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.fonse_tv_emblem),
                    contentDescription = "Logo Fonse TV",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .height(34.dp)
                        .clip(RoundedCornerShape(6.dp))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Fonse TV",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.4.sp
                        )
                    )
                    Box(
                        modifier = Modifier
                            .width(56.dp)
                            .height(2.5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(MinimalColors.Accent)
                    )
                }
            }

            NavPill(
                label = LauncherTab.HOME.label,
                icon = Icons.Rounded.Home,
                selected = activeTab == LauncherTab.HOME,
                onClick = { onSelectTab(LauncherTab.HOME) },
                modifier = Modifier
                    .let { if (activeTab == LauncherTab.HOME) it.then(activeTabModifier) else it }
                    .let { if (homeTabFocusRequester != null) it.focusRequester(homeTabFocusRequester) else it }
            )
            NavPill(
                label = LauncherTab.SEARCH.label,
                icon = Icons.Rounded.Search,
                selected = activeTab == LauncherTab.SEARCH,
                onClick = { onSelectTab(LauncherTab.SEARCH) },
                modifier = if (activeTab == LauncherTab.SEARCH) activeTabModifier else Modifier
            )
            NavPill(
                label = LauncherTab.APPS.label,
                icon = Icons.Rounded.Apps,
                selected = activeTab == LauncherTab.APPS,
                onClick = { onSelectTab(LauncherTab.APPS) },
                modifier = if (activeTab == LauncherTab.APPS) activeTabModifier else Modifier
            )
            NavPill(
                label = LauncherTab.INPUTS.label,
                icon = Icons.Rounded.SettingsInputHdmi,
                selected = activeTab == LauncherTab.INPUTS,
                onClick = { onSelectTab(LauncherTab.INPUTS) },
                modifier = if (activeTab == LauncherTab.INPUTS) activeTabModifier else Modifier
            )
            NavPill(
                label = LauncherTab.SETTINGS.label,
                icon = Icons.Rounded.Tune,
                selected = activeTab == LauncherTab.SETTINGS,
                onClick = { onSelectTab(LauncherTab.SETTINGS) },
                modifier = if (activeTab == LauncherTab.SETTINGS) activeTabModifier else Modifier
            )
        }

        // Acceso directo a Ajustes del televisor (imagen AiPQ / 144Hz / sonido) + reloj
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            NavPill(
                label = "Ajustes TV",
                icon = Icons.Rounded.Settings,
                selected = false,
                onClick = onOpenSystemSettings
            )
            Text(
                text = timeText,
                maxLines = 1,
                softWrap = false,
                style = MaterialTheme.typography.titleLarge.copy(
                    color = MinimalColors.TextSecondary,
                    fontWeight = FontWeight.Medium
                )
            )
        }
    }
}

@Composable
private fun NavPill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = LocalReducedMotion.current
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(999.dp)),
        colors = ClickableSurfaceDefaults.colors(
            // Referencia open-ui (Shots 1039538186): pestaña activa marcada claramente en rojo/blanco
            containerColor = if (selected) MinimalColors.Accent.copy(alpha = 0.28f) else Color.Transparent,
            focusedContainerColor = MinimalColors.Accent,
            contentColor = if (selected) Color.White else MinimalColors.TextSecondary,
            focusedContentColor = Color.White
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (reducedMotion) 1.0f else 1.05f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    if (selected) 1.5.dp else 1.dp,
                    if (selected) MinimalColors.Accent else MinimalColors.BorderIdle
                ),
                shape = RoundedCornerShape(999.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(2.dp, Color.White),
                shape = RoundedCornerShape(999.dp)
            )
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp)
            )
        }
    }
}

@Composable
fun SectionHeader(
    title: String,
    badge: String? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 40.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge
        )
        if (!badge.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(MinimalColors.SurfaceElevated)
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelMedium.copy(color = MinimalColors.TextSecondary)
                )
            }
        }
    }
}

@Composable
fun AppTileCard(
    app: AppItem,
    isEditMode: Boolean,
    isBeingReordered: Boolean = false,
    onClick: () -> Unit,
    onOpenMenu: () -> Unit,
    onMoveLeft: () -> Unit = {},
    onMoveRight: () -> Unit = {},
    onFinishReorder: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var longPressConsumed by remember(app.packageName) { mutableStateOf(false) }
    val reorderFocusRequester = remember { FocusRequester() }
    val reducedMotion = LocalReducedMotion.current

    LaunchedEffect(isBeingReordered) {
        if (isBeingReordered) {
            runCatching { reorderFocusRequester.requestFocus() }
        }
    }

    Surface(
        onClick = {
            when {
                isBeingReordered -> onFinishReorder()
                isEditMode -> onOpenMenu()
                else -> onClick()
            }
        },
        modifier = modifier
            .focusRequester(reorderFocusRequester)
            .width(178.dp)
            .height(104.dp)
            .alpha(if (app.isHidden) 0.55f else 1f)
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val code = native.keyCode

                // Mientras se está moviendo esta app, las flechas ◀ ▶ la desplazan en tiempo real
                if (isBeingReordered) {
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        when (code) {
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                            AndroidKeyEvent.KEYCODE_DPAD_UP -> {
                                onMoveLeft()
                                return@onPreviewKeyEvent true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> {
                                onMoveRight()
                                return@onPreviewKeyEvent true
                            }
                            AndroidKeyEvent.KEYCODE_DPAD_CENTER,
                            AndroidKeyEvent.KEYCODE_ENTER,
                            AndroidKeyEvent.KEYCODE_NUMPAD_ENTER,
                            AndroidKeyEvent.KEYCODE_BACK -> {
                                onFinishReorder()
                                return@onPreviewKeyEvent true
                            }
                        }
                    } else if (keyEvent.type == KeyEventType.KeyUp) {
                        if (code == AndroidKeyEvent.KEYCODE_DPAD_LEFT ||
                            code == AndroidKeyEvent.KEYCODE_DPAD_RIGHT ||
                            code == AndroidKeyEvent.KEYCODE_DPAD_UP ||
                            code == AndroidKeyEvent.KEYCODE_DPAD_DOWN
                        ) {
                            return@onPreviewKeyEvent true
                        }
                    }
                    return@onPreviewKeyEvent false
                }

                val isSelectKey = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                    code == AndroidKeyEvent.KEYCODE_ENTER ||
                    code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                val isMenuKey = code == AndroidKeyEvent.KEYCODE_INFO ||
                    code == AndroidKeyEvent.KEYCODE_BOOKMARK

                when {
                    isMenuKey && keyEvent.type == KeyEventType.KeyDown -> {
                        onOpenMenu()
                        true
                    }
                    isSelectKey && keyEvent.type == KeyEventType.KeyDown && native.repeatCount > 0 -> {
                        if (!longPressConsumed) {
                            longPressConsumed = true
                            onOpenMenu()
                        }
                        true
                    }
                    isSelectKey && keyEvent.type == KeyEventType.KeyUp && longPressConsumed -> {
                        longPressConsumed = false
                        true
                    }
                    else -> false
                }
            },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MinimalColors.Surface,
            focusedContainerColor = MinimalColors.SurfaceElevated
        ),
        scale = ClickableSurfaceDefaults.scale(
            focusedScale = if (reducedMotion) 1.0f else if (isBeingReordered) 1.09f else 1.07f
        ),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(
                    if (isBeingReordered) 3.dp else if (isEditMode) 1.5.dp else 1.dp,
                    if (isBeingReordered) MinimalColors.Accent else if (isEditMode) MinimalColors.Accent.copy(alpha = 0.55f) else MinimalColors.BorderIdle
                ),
                shape = RoundedCornerShape(14.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(
                    if (isBeingReordered || reducedMotion) 3.dp else 2.5.dp,
                    if (isBeingReordered || isEditMode || reducedMotion) Color.White else MinimalColors.Accent
                ),
                shape = RoundedCornerShape(14.dp)
            )
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = if (reducedMotion) {
                Glow.None
            } else {
                Glow(
                    elevationColor = MinimalColors.Accent.copy(alpha = if (isBeingReordered) 0.65f else 0.40f),
                    elevation = if (isBeingReordered) 14.dp else 10.dp
                )
            }
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (app.banner != null) {
                AsyncImage(
                    model = app.banner,
                    contentDescription = app.label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))
                            )
                        )
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (app.icon != null) {
                        AsyncImage(
                            model = app.icon,
                            contentDescription = app.label,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Text(
                        text = app.label,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (isBeingReordered) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 6.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MinimalColors.Accent)
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "◀ Mover · OK listo ▶",
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (isEditMode) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MinimalColors.Accent.copy(alpha = 0.95f))
                                .padding(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Organizar",
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                    if (app.isHidden) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.75f))
                                .padding(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VisibilityOff,
                                contentDescription = "Oculta",
                                tint = MinimalColors.Danger,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                    if (app.isPinned) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.65f))
                                .padding(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PushPin,
                                contentDescription = "Fijada",
                                tint = MinimalColors.Accent,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

internal class SelectLongPressTracker {
    var longPressConsumed: Boolean = false
        private set

    /**
     * Devuelve un par (consumeEvent, triggerLongPress):
     *  - Al iniciar una pulsación nueva (KeyDown con repeatCount == 0), reinicia siempre el estado.
     *  - En la primera repetición (KeyDown con repeatCount > 0), marca longPressConsumed y dispara onLongPress una sola vez.
     *  - En KeyUp con longPressConsumed activo, consume el KeyUp y limpia el estado para evitar onClick.
     */
    fun onSelectKeyEvent(isKeyDown: Boolean, isKeyUp: Boolean, repeatCount: Int): Pair<Boolean, Boolean> {
        return when {
            isKeyDown && repeatCount == 0 -> {
                longPressConsumed = false
                false to false
            }
            isKeyDown && repeatCount > 0 -> {
                val shouldTrigger = !longPressConsumed
                longPressConsumed = true
                true to shouldTrigger
            }
            isKeyUp && longPressConsumed -> {
                longPressConsumed = false
                true to false
            }
            else -> false to false
        }
    }

    fun shouldAllowClick(): Boolean = !longPressConsumed

    fun onFocusLost() {
        longPressConsumed = false
    }
}

@Composable
fun NativeMediaCard(
    item: NativeRecommendation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocused: () -> Unit = {},
    onLongPress: () -> Unit = {}
) {
    val reducedMotion = LocalReducedMotion.current
    val longPressTracker = remember(item.packageName, item.id) { SelectLongPressTracker() }
    Surface(
        onClick = {
            if (longPressTracker.shouldAllowClick()) {
                onClick()
            }
        },
        modifier = modifier
            .width(250.dp)
            .height(152.dp)
            .onFocusChanged { focusState ->
                if (focusState.isFocused) {
                    onFocused()
                } else {
                    longPressTracker.onFocusLost()
                }
            }
            .onPreviewKeyEvent { keyEvent ->
                val native = keyEvent.nativeKeyEvent
                val code = native.keyCode
                val isSelectKey = code == AndroidKeyEvent.KEYCODE_DPAD_CENTER ||
                    code == AndroidKeyEvent.KEYCODE_ENTER ||
                    code == AndroidKeyEvent.KEYCODE_NUMPAD_ENTER
                if (!isSelectKey) return@onPreviewKeyEvent false

                val (consume, triggerLongPress) = longPressTracker.onSelectKeyEvent(
                    isKeyDown = keyEvent.type == KeyEventType.KeyDown,
                    isKeyUp = keyEvent.type == KeyEventType.KeyUp,
                    repeatCount = native.repeatCount
                )
                if (triggerLongPress) {
                    onLongPress()
                }
                consume
            },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MinimalColors.Surface,
            focusedContainerColor = MinimalColors.SurfaceElevated
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (reducedMotion) 1.0f else 1.05f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, MinimalColors.BorderIdle),
                shape = RoundedCornerShape(14.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(
                    if (reducedMotion) 3.dp else 2.5.dp,
                    if (reducedMotion) Color.White else MinimalColors.Accent
                ),
                shape = RoundedCornerShape(14.dp)
            )
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = if (reducedMotion) {
                Glow.None
            } else {
                Glow(
                    elevationColor = MinimalColors.Accent.copy(alpha = 0.30f),
                    elevation = 10.dp
                )
            }
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.15f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.90f)
                            )
                        )
                    )
            )

            // Etiqueta de la app instalada
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = item.appName,
                    style = MaterialTheme.typography.labelMedium.copy(
                        color = MinimalColors.Accent,
                        fontSize = 11.sp
                    ),
                    maxLines = 1
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 14.sp,
                        color = Color.White
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!item.subtitle.isNullOrBlank()) {
                    Text(
                        text = item.subtitle,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 12.sp,
                            color = MinimalColors.TextSecondary
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (item.progressFraction > 0.01f) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.25f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(item.progressFraction)
                                .background(MinimalColors.Accent)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun TmdbPosterCard(
    item: TmdbRecommendation,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showProviderBadge: Boolean = false,
    onFocused: () -> Unit = {}
) {
    val reducedMotion = LocalReducedMotion.current
    Surface(
        onClick = onClick,
        modifier = modifier
            .width(168.dp)
            .height(256.dp)
            .onFocusChanged { if (it.isFocused) onFocused() },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(14.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = MinimalColors.Surface,
            focusedContainerColor = MinimalColors.SurfaceElevated
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = if (reducedMotion) 1.0f else 1.06f),
        border = ClickableSurfaceDefaults.border(
            border = Border(
                border = BorderStroke(1.dp, MinimalColors.BorderIdle),
                shape = RoundedCornerShape(14.dp)
            ),
            focusedBorder = Border(
                border = BorderStroke(
                    if (reducedMotion) 3.dp else 2.5.dp,
                    if (reducedMotion) Color.White else MinimalColors.Accent
                ),
                shape = RoundedCornerShape(14.dp)
            )
        ),
        glow = ClickableSurfaceDefaults.glow(
            focusedGlow = if (reducedMotion) {
                Glow.None
            } else {
                Glow(
                    elevationColor = MinimalColors.Accent.copy(alpha = 0.35f),
                    elevation = 12.dp
                )
            }
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!item.posterUrl.isNullOrBlank()) {
                AsyncImage(
                    model = item.posterUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Black.copy(alpha = 0.25f),
                            0.5f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.94f)
                        )
                    )
            )

            if (showProviderBadge && item.availableInstalledApps.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MinimalColors.Accent.copy(alpha = 0.92f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = item.availableInstalledApps.first().providerName,
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                }
            }

            if (item.voteAverage > 0.0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = String.format(Locale.US, "%.1f", item.voteAverage),
                        style = MaterialTheme.typography.labelMedium.copy(
                            color = MinimalColors.Accent,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(10.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 13.sp,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.releaseYear.isNotBlank()) {
                    Text(
                        text = "${item.releaseYear} · ${item.mediaType.labelEs}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 11.sp,
                            color = MinimalColors.TextSecondary
                        )
                    )
                }
            }
        }
    }
}

private fun formatNow(): String {
    return SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
}
