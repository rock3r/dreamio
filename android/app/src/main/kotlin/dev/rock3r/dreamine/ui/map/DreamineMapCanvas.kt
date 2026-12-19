package dev.rock3r.dreamine.ui.map

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.rock3r.dreamine.model.CarpetZone
import dev.rock3r.dreamine.model.FurnitureItem
import dev.rock3r.dreamine.model.MapEditTool
import dev.rock3r.dreamine.model.MapPoint
import dev.rock3r.dreamine.model.MapRect
import dev.rock3r.dreamine.model.NoGoZone
import dev.rock3r.dreamine.model.Room
import dev.rock3r.dreamine.model.RoomKind
import dev.rock3r.dreamine.model.SavedMap
import dev.rock3r.dreamine.theme.DreamineTheme
import dev.rock3r.dreamine.theme.LocalReduceMotion
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private data class MapTransform(
    val originX: Float,
    val originY: Float,
    val width: Float,
    val height: Float,
) {
    fun toPx(p: MapPoint) = Offset(originX + p.x * width, originY + p.y * height)
    fun toNormalized(o: Offset) = MapPoint(((o.x - originX) / width).coerceIn(0f, 1f), ((o.y - originY) / height).coerceIn(0f, 1f))
}

private fun mapTransform(size: IntSize, zoom: Float, pan: Offset, pad: Float): MapTransform {
    val baseW = (size.width - pad * 2).coerceAtLeast(1f)
    val baseH = (size.height - pad * 2).coerceAtLeast(1f)
    val side = min(baseW, baseH) * zoom
    return MapTransform(
        originX = pad + (baseW - side) / 2f + pan.x,
        originY = pad + (baseH - side) / 2f + pan.y,
        width = side,
        height = side,
    )
}

private fun panLimit(size: IntSize, zoom: Float, pad: Float): Pair<Float, Float> {
    val baseW = (size.width - pad * 2).coerceAtLeast(1f)
    val baseH = (size.height - pad * 2).coerceAtLeast(1f)
    val side = min(baseW, baseH) * zoom
    return ((side - baseW) / 2f).coerceAtLeast(0f) to ((side - baseH) / 2f).coerceAtLeast(0f)
}

@Composable
fun DreamineMapCanvas(
    map: SavedMap,
    selectedRoomIds: Set<Int>,
    editTool: MapEditTool,
    findRobotActive: Boolean,
    modifier: Modifier = Modifier,
    mapImage: ImageBitmap? = null,
    onRoomTap: (Int) -> Unit = {},
    cleanZone: MapRect? = null,
    cleanSpot: MapPoint? = null,
    onCreateNoGo: (MapRect) -> Unit = {},
    onCreateWall: (MapPoint, MapPoint) -> Unit = { _, _ -> },
    onCreateCarpet: (MapRect) -> Unit = {},
    onCreateNoMop: (MapRect) -> Unit = {},
    onCreateFurniture: (MapPoint) -> Unit = {},
    onCreateZone: (MapRect) -> Unit = {},
    onCreateSpot: (MapPoint) -> Unit = {},
    compact: Boolean = false,
    showControls: Boolean = true,
    interactive: Boolean = true,
) {
    val scheme = MaterialTheme.colorScheme
    val currentMap by rememberUpdatedState(map)
    val currentOnRoomTap by rememberUpdatedState(onRoomTap)
    val currentOnCreateNoGo by rememberUpdatedState(onCreateNoGo)
    val currentOnCreateWall by rememberUpdatedState(onCreateWall)
    val currentOnCreateCarpet by rememberUpdatedState(onCreateCarpet)
    val currentOnCreateNoMop by rememberUpdatedState(onCreateNoMop)
    val currentOnCreateFurniture by rememberUpdatedState(onCreateFurniture)
    val currentOnCreateZone by rememberUpdatedState(onCreateZone)
    val currentOnCreateSpot by rememberUpdatedState(onCreateSpot)
    val reduceMotion = LocalReduceMotion.current
    val pulse = if (findRobotActive && !reduceMotion) {
        val transition = rememberInfiniteTransition(label = "findRobot")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = DreamineTheme.motion.ambientLoop(1600),
            label = "findPulse",
        )
        value
    } else 0f
    val textMeasurer = rememberTextMeasurer()
    val motion = DreamineTheme.motion
    val robotX by animateFloatAsState(map.robotPosition.x, motion.dataSpatial(), label = "robotX")
    val robotY by animateFloatAsState(map.robotPosition.y, motion.dataSpatial(), label = "robotY")
    val robotHeading by animateFloatAsState(map.robotHeadingDeg, motion.dataSpatial(), label = "robotHeading")
    val density = LocalDensity.current
    val padPx = with(density) { 10.dp.toPx() }

    var zoom by rememberSaveable(map.id) { mutableFloatStateOf(1f) }
    var panX by rememberSaveable(map.id) { mutableFloatStateOf(0f) }
    var panY by rememberSaveable(map.id) { mutableFloatStateOf(0f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var dragStart by remember(map.id, editTool) { mutableStateOf<Offset?>(null) }
    var dragEnd by remember(map.id, editTool) { mutableStateOf<Offset?>(null) }

    val transformAt: (IntSize) -> MapTransform = { size -> mapTransform(size, zoom, Offset(panX, panY), padPx) }

    val roomPalette = listOf(
        scheme.primaryContainer to scheme.onPrimaryContainer,
        scheme.secondaryContainer to scheme.onSecondaryContainer,
        scheme.tertiaryContainer to scheme.onTertiaryContainer,
        scheme.surfaceContainerHighest to scheme.onSurface,
        scheme.primaryContainer.copy(alpha = 0.72f) to scheme.onPrimaryContainer,
        scheme.tertiaryContainer.copy(alpha = 0.78f) to scheme.onTertiaryContainer,
        scheme.secondaryContainer.copy(alpha = 0.75f) to scheme.onSecondaryContainer,
    )

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.surfaceContainerLow)
            .onSizeChanged { canvasSize = it }
            .semantics { contentDescription = "Interactive map of ${map.name}" },
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!interactive) Modifier.pointerInput(map.id) {
                    detectTapGestures { currentOnRoomTap(0) }
                } else Modifier)
                .pointerInput(map.id, editTool, canvasSize) {
                    when (editTool) {
                        MapEditTool.None -> detectTapGestures { pos ->
                            val t = mapTransform(canvasSize, zoom, Offset(panX, panY), padPx)
                            val p = t.toNormalized(pos)
                            currentMap.rooms.firstOrNull { pointInPolygon(p, it.polygon) }?.let { currentOnRoomTap(it.id) }
                        }
                        MapEditTool.Spot -> detectTapGestures { pos ->
                            val t = mapTransform(canvasSize, zoom, Offset(panX, panY), padPx)
                            currentOnCreateSpot(t.toNormalized(pos))
                        }
                        MapEditTool.Furniture -> detectTapGestures { pos ->
                            val t = mapTransform(canvasSize, zoom, Offset(panX, panY), padPx)
                            currentOnCreateFurniture(t.toNormalized(pos))
                        }
                        MapEditTool.NoGoZone, MapEditTool.Carpet, MapEditTool.NoMopZone, MapEditTool.Zone -> detectDragGestures(
                            onDragStart = { pos -> dragStart = pos; dragEnd = pos },
                            onDrag = { change, amount ->
                                val end = (dragEnd ?: change.position) + amount
                                dragEnd = Offset(end.x.coerceIn(0f, canvasSize.width.toFloat()), end.y.coerceIn(0f, canvasSize.height.toFloat()))
                                change.consume()
                            },
                            onDragEnd = {
                                val t = mapTransform(canvasSize, zoom, Offset(panX, panY), padPx)
                                val start = dragStart
                                val end = dragEnd
                                if (start != null && end != null) {
                                    val a = t.toNormalized(start)
                                    val b = t.toNormalized(end)
                                    val rect = MapRect(min(a.x, b.x), min(a.y, b.y), maxOf(a.x, b.x), maxOf(a.y, b.y))
                                    if (rect.width > 0.02f && rect.height > 0.02f) {
                                        when (editTool) {
                                            MapEditTool.NoGoZone -> currentOnCreateNoGo(rect)
                                            MapEditTool.Zone -> currentOnCreateZone(rect)
                                            MapEditTool.NoMopZone -> currentOnCreateNoMop(rect)
                                            else -> currentOnCreateCarpet(rect)
                                        }
                                    }
                                }
                                dragStart = null
                                dragEnd = null
                            },
                            onDragCancel = { dragStart = null; dragEnd = null },
                        )
                        MapEditTool.Wall -> detectDragGestures(
                            onDragStart = { pos -> dragStart = pos; dragEnd = pos },
                            onDrag = { change, amount ->
                                val end = (dragEnd ?: change.position) + amount
                                dragEnd = Offset(end.x.coerceIn(0f, canvasSize.width.toFloat()), end.y.coerceIn(0f, canvasSize.height.toFloat()))
                                change.consume()
                            },
                            onDragEnd = {
                                val t = mapTransform(canvasSize, zoom, Offset(panX, panY), padPx)
                                val start = dragStart
                                val end = dragEnd
                                if (start != null && end != null) {
                                    val a = t.toNormalized(start)
                                    val b = t.toNormalized(end)
                                    if (kotlin.math.hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) > 0.03) currentOnCreateWall(a, b)
                                }
                                dragStart = null
                                dragEnd = null
                            },
                            onDragCancel = { dragStart = null; dragEnd = null },
                        )
                    }
                }
                .pointerInput(map.id, editTool, canvasSize, interactive) {
                    if (!interactive) return@pointerInput
                    if (editTool == MapEditTool.None) {
                        detectTransformGestures { _, panChange, zoomChange, _ ->
                            zoom = (zoom * zoomChange).coerceIn(1f, 3.2f)
                            val (limitX, limitY) = panLimit(canvasSize, zoom, padPx)
                            panX = (panX + panChange.x).coerceIn(-limitX, limitX)
                            panY = (panY + panChange.y).coerceIn(-limitY, limitY)
                        }
                    } else {
                        detectTwoFingerTransform { panChange, zoomChange ->
                            zoom = (zoom * zoomChange).coerceIn(1f, 3.2f)
                            val (limitX, limitY) = panLimit(canvasSize, zoom, padPx)
                            panX = (panX + panChange.x).coerceIn(-limitX, limitX)
                            panY = (panY + panChange.y).coerceIn(-limitY, limitY)
                        }
                    }
                },
        ) {
            val t = transformAt(canvasSize)
            drawRect(if (mapImage != null) scheme.surfaceContainerLowest else scheme.surfaceContainerLow)
            if (mapImage == null) {
                // Paper grid
                val gridColor = scheme.outlineVariant.copy(alpha = 0.22f)
                val step = 40.dp.toPx()
                var gx = t.originX % step
                while (gx < size.width) {
                    drawLine(gridColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                    gx += step
                }
                var gy = t.originY % step
                while (gy < size.height) {
                    drawLine(gridColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                    gy += step
                }
                // Soft floor slab
                drawRoundRect(
                    color = scheme.surfaceContainerHighest.copy(alpha = 0.65f),
                    topLeft = Offset(t.originX - 4.dp.toPx(), t.originY - 4.dp.toPx()),
                    size = Size(t.width + 8.dp.toPx(), t.height + 8.dp.toPx()),
                    cornerRadius = CornerRadius(18.dp.toPx()),
                )
            } else {
                drawImage(
                    image = mapImage,
                    dstOffset = IntOffset(t.originX.roundToInt(), t.originY.roundToInt()),
                    dstSize = IntSize(t.width.roundToInt().coerceAtLeast(1), t.height.roundToInt().coerceAtLeast(1)),
                )
            }

            // Rooms
            map.rooms.forEachIndexed { index, room ->
                val selected = room.id in selectedRoomIds
                if (mapImage != null) {
                    if (selected) {
                        val c = t.toPx(polygonCentroid(room.polygon))
                        drawCircle(scheme.primary.copy(alpha = 0.88f), radius = 10.dp.toPx(), center = c)
                        drawCircle(scheme.onPrimary, radius = 3.5.dp.toPx(), center = c)
                    }
                    return@forEachIndexed
                }
                val path = Path().apply {
                    room.polygon.forEachIndexed { i, p ->
                        val o = t.toPx(p)
                        if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y)
                    }
                    close()
                }
                val (baseColor, _) = roomPalette[index % roomPalette.size]
                drawPath(
                    path = path,
                    color = if (selected) scheme.primaryContainer else baseColor,
                    style = androidx.compose.ui.graphics.drawscope.Fill,
                )
                drawPath(
                    path = path,
                    color = scheme.outline.copy(alpha = 0.55f),
                    style = Stroke(width = if (selected) 2.4.dp.toPx() else 1.4.dp.toPx(), join = StrokeJoin.Round),
                )
                if (selected) {
                    drawPath(
                        path = path,
                        color = scheme.primary,
                        style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round),
                    )
                }
            }

            // Carpets
            if (mapImage == null) map.carpets.forEach { carpet ->
                val a = t.toPx(MapPoint(carpet.rect.left, carpet.rect.top))
                val b = t.toPx(MapPoint(carpet.rect.right, carpet.rect.bottom))
                val rectSize = Size(b.x - a.x, b.y - a.y)
                drawRoundRect(
                    color = scheme.tertiaryContainer.copy(alpha = 0.74f),
                    topLeft = a,
                    size = rectSize,
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
                drawRoundRect(
                    color = scheme.tertiary.copy(alpha = 0.8f),
                    topLeft = a,
                    size = rectSize,
                    cornerRadius = CornerRadius(8.dp.toPx()),
                    style = Stroke(width = 1.4.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f))),
                )
                if (!compact && editTool == MapEditTool.Carpet) {
                    val label = textMeasurer.measure(AnnotatedString(carpet.label), style = TextStyle(color = scheme.onTertiaryContainer, fontSize = 8.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    if (label.size.width < rectSize.width - 6.dp.toPx()) {
                        drawText(label, topLeft = Offset(a.x + 5.dp.toPx(), b.y - label.size.height - 4.dp.toPx()))
                    }
                }
            }

            // No-mop zones
            if (mapImage == null) map.noMopZones.forEach { zone ->
                val a = t.toPx(MapPoint(zone.rect.left, zone.rect.top))
                val b = t.toPx(MapPoint(zone.rect.right, zone.rect.bottom))
                val sizeZ = Size(b.x - a.x, b.y - a.y)
                drawRoundRect(scheme.secondaryContainer.copy(alpha = 0.34f), topLeft = a, size = sizeZ, cornerRadius = CornerRadius(8.dp.toPx()))
                drawRoundRect(scheme.secondary, topLeft = a, size = sizeZ, cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(1.8.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))))
                if (!compact) {
                    val label = textMeasurer.measure(AnnotatedString("No-mop"), style = TextStyle(color = scheme.onSecondaryContainer, fontSize = 8.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    drawRoundRect(scheme.secondaryContainer.copy(alpha = 0.95f), topLeft = Offset(a.x + 3.dp.toPx(), a.y + 3.dp.toPx()), size = Size(label.size.width + 8.dp.toPx(), label.size.height + 2.dp.toPx()), cornerRadius = CornerRadius(4.dp.toPx()))
                    drawText(label, topLeft = Offset(a.x + 7.dp.toPx(), a.y + 4.dp.toPx()))
                }
            }

            // No-go zones
            if (mapImage == null) map.noGoZones.forEach { zone ->
                val a = t.toPx(MapPoint(zone.rect.left, zone.rect.top))
                val b = t.toPx(MapPoint(zone.rect.right, zone.rect.bottom))
                val sizeZ = Size(b.x - a.x, b.y - a.y)
                val path = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(a.x, a.y, b.x, b.y, CornerRadius(6.dp.toPx()))) }
                clipPath(path) {
                    drawRect(scheme.error.copy(alpha = 0.16f), topLeft = a, size = sizeZ)
                    val stripe = 7.dp.toPx()
                    var x = a.x - sizeZ.height
                    while (x < b.x) {
                        drawLine(scheme.error.copy(alpha = 0.42f), Offset(x, b.y), Offset(x + sizeZ.height, a.y), strokeWidth = 1.2.dp.toPx())
                        x += stripe
                    }
                }
                drawRoundRect(
                    color = scheme.error,
                    topLeft = a,
                    size = sizeZ,
                    cornerRadius = CornerRadius(6.dp.toPx()),
                    style = Stroke(width = 1.8.dp.toPx()),
                )
                if (!compact) {
                    val label = textMeasurer.measure(AnnotatedString("No-go"), style = TextStyle(color = scheme.onErrorContainer, fontSize = 8.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    drawRoundRect(
                        color = scheme.errorContainer.copy(alpha = 0.95f),
                        topLeft = Offset(a.x + 3.dp.toPx(), a.y + 3.dp.toPx()),
                        size = Size(label.size.width + 8.dp.toPx(), label.size.height + 2.dp.toPx()),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                    drawText(label, topLeft = Offset(a.x + 7.dp.toPx(), a.y + 4.dp.toPx()))
                }
            }

            // Walls (custom + explicit partitions)
            if (mapImage == null) map.walls.forEach { wall ->
                val a = t.toPx(wall.start)
                val b = t.toPx(wall.end)
                drawLine(scheme.outline, a, b, strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
                drawLine(scheme.surfaceContainerLowest, a, b, strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
            }

            // Furniture: only shown while placing/moving furniture so it never obscures room labels.
            if (editTool == MapEditTool.Furniture && mapImage == null) {
                map.furniture.forEach { item ->
                    val p = t.toPx(item.point)
                    val r = (if (compact) 4.dp.toPx() else 6.dp.toPx())
                    drawCircle(scheme.surfaceContainerLowest.copy(alpha = 0.92f), radius = r + 2f, center = p)
                    drawCircle(scheme.secondary.copy(alpha = 0.75f), radius = r, center = p)
                    drawCircle(scheme.onSecondary.copy(alpha = 0.55f), radius = r * 0.42f, center = p)
                    val label = textMeasurer.measure(AnnotatedString(item.label), style = TextStyle(color = scheme.onSurface, fontSize = 8.sp), maxLines = 1)
                    if (label.size.width < t.width * 0.28f) {
                        drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y + r + 2.dp.toPx()))
                    }
                }
            }

            // Room labels are drawn last over polygon fills and rug overlays with an opaque pill backdrop.
            if (mapImage == null) {
                val robotPx = t.toPx(map.robotPosition)
                map.rooms.forEachIndexed { index, room ->
                    val selected = room.id in selectedRoomIds
                    val center = t.toPx(polygonCentroid(room.polygon))
                    val nearRobot = kotlin.math.hypot((center.x - robotPx.x).toDouble(), (center.y - robotPx.y).toDouble()) < 34.dp.toPx()
                    val labelCenter = if (nearRobot) Offset(center.x, center.y - 18.dp.toPx()) else center
                    val maxTextWidth = (t.width * 0.42f).toInt().coerceAtLeast(1)
                    val nameLayout = textMeasurer.measure(
                        AnnotatedString(room.name),
                        style = TextStyle(
                            color = scheme.onSurface,
                            fontSize = if (compact) 10.sp else 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = maxTextWidth),
                    )
                    val areaLayout = if (!compact) textMeasurer.measure(
                        AnnotatedString("%.1f m²".format(room.areaSqM)),
                        style = TextStyle(color = scheme.onSurfaceVariant, fontSize = 9.sp),
                        maxLines = 1,
                        constraints = Constraints(maxWidth = maxTextWidth),
                    ) else null
                    val pillW = maxOf(nameLayout.size.width, areaLayout?.size?.width ?: 0).toFloat() + 12.dp.toPx()
                    val pillH = nameLayout.size.height.toFloat() + (areaLayout?.size?.height ?: 0) + 8.dp.toPx()
                    val pillLeft = (labelCenter.x - pillW / 2f).coerceIn(t.originX + 2.dp.toPx(), t.originX + t.width - pillW - 2.dp.toPx())
                    val pillTop = (labelCenter.y - pillH / 2f).coerceIn(t.originY + 2.dp.toPx(), t.originY + t.height - pillH - 2.dp.toPx())
                    drawRoundRect(
                        color = scheme.surfaceContainer.copy(alpha = 0.90f),
                        topLeft = Offset(pillLeft, pillTop),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                    if (selected) {
                        drawRoundRect(
                            color = scheme.primary,
                            topLeft = Offset(pillLeft, pillTop),
                            size = Size(pillW, pillH),
                            cornerRadius = CornerRadius(6.dp.toPx()),
                            style = Stroke(1.4.dp.toPx()),
                        )
                    }
                    drawText(nameLayout, topLeft = Offset(labelCenter.x - nameLayout.size.width / 2f, pillTop + 4.dp.toPx()))
                    if (areaLayout != null) {
                        drawText(areaLayout, topLeft = Offset(labelCenter.x - areaLayout.size.width / 2f, pillTop + 4.dp.toPx() + nameLayout.size.height))
                    }
                }
            }

            // Selected zone / spot for the next clean
            cleanZone?.let { zone ->
                val a = t.toPx(MapPoint(zone.left, zone.top))
                val b = t.toPx(MapPoint(zone.right, zone.bottom))
                val sizeZ = Size(b.x - a.x, b.y - a.y)
                drawRoundRect(scheme.primary.copy(alpha = 0.16f), topLeft = a, size = sizeZ, cornerRadius = CornerRadius(8.dp.toPx()))
                drawRoundRect(scheme.primary, topLeft = a, size = sizeZ, cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(2.2.dp.toPx()))
                val label = textMeasurer.measure(AnnotatedString("Zone clean"), style = TextStyle(color = scheme.onPrimaryContainer, fontSize = 8.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                drawRoundRect(scheme.primaryContainer.copy(alpha = 0.92f), topLeft = Offset(a.x + 4.dp.toPx(), a.y + 4.dp.toPx()), size = Size(label.size.width + 8.dp.toPx(), label.size.height + 2.dp.toPx()), cornerRadius = CornerRadius(4.dp.toPx()))
                drawText(label, topLeft = Offset(a.x + 8.dp.toPx(), a.y + 5.dp.toPx()))
            }
            cleanSpot?.let { spotNorm ->
                val spot = t.toPx(spotNorm)
                drawCircle(scheme.primary.copy(alpha = 0.16f), radius = 23.dp.toPx(), center = spot)
                drawCircle(scheme.primary.copy(alpha = 0.28f), radius = 15.dp.toPx(), center = spot, style = Stroke(1.5.dp.toPx()))
                drawCircle(scheme.primary, radius = 5.dp.toPx(), center = spot)
            }

            // Cleaning path
            if (map.path.size > 1) {
                val path = Path().apply {
                    val first = t.toPx(map.path.first())
                    moveTo(first.x, first.y)
                    map.path.drop(1).forEach { p -> val o = t.toPx(p); lineTo(o.x, o.y) }
                }
                drawPath(
                    path,
                    color = scheme.primary.copy(alpha = 0.6f),
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 8f))),
                )
            }

            // Dock (HA raster maps already include the dock icon)
            if (mapImage == null) {
                val dock = t.toPx(map.dockPosition)
                val dockSize = Size(if (compact) 12.dp.toPx() else 18.dp.toPx(), if (compact) 18.dp.toPx() else 28.dp.toPx())
                drawRoundRect(
                    color = scheme.inverseSurface.copy(alpha = 0.86f),
                    topLeft = Offset(dock.x - dockSize.width / 2f, dock.y - dockSize.height / 2f),
                    size = dockSize,
                    cornerRadius = CornerRadius(5.dp.toPx()),
                )
                drawRoundRect(
                    color = scheme.inverseOnSurface.copy(alpha = 0.8f),
                    topLeft = Offset(dock.x - dockSize.width / 2f + 2.dp.toPx(), dock.y - dockSize.height / 2f + 2.dp.toPx()),
                    size = Size(dockSize.width - 4.dp.toPx(), dockSize.height * 0.34f),
                    cornerRadius = CornerRadius(3.dp.toPx()),
                )
                if (!compact) {
                    val label = textMeasurer.measure(AnnotatedString("Dock"), style = TextStyle(color = scheme.onSurface, fontSize = 8.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    drawText(label, topLeft = Offset(dock.x - label.size.width / 2f, dock.y + dockSize.height / 2f + 2.dp.toPx()))
                }
            }

            // Robot
            val robot = t.toPx(MapPoint(robotX, robotY))
            val robotR = if (compact) 8.dp.toPx() else 13.dp.toPx()
            if (findRobotActive) {
                drawCircle(scheme.primary.copy(alpha = 0.16f), radius = robotR * 3.2f, center = robot)
                drawCircle(scheme.primary.copy(alpha = 0.24f), radius = robotR * 2.1f, center = robot, style = Stroke(1.5.dp.toPx()))
                if (!reduceMotion) {
                    drawCircle(
                        color = scheme.primary.copy(alpha = (1f - pulse) * 0.45f),
                        radius = robotR * (2.3f + pulse * 3.2f),
                        center = robot,
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
            val heading = Math.toRadians(robotHeading.toDouble())
            if (mapImage != null) {
                // Keep HA's crisp raster robot icon visible: draw only a slim heading halo.
                val halo = 15.dp.toPx()
                drawCircle(scheme.primary.copy(alpha = 0.90f), radius = halo, center = robot, style = Stroke(2.dp.toPx()))
                val edge = Offset(robot.x + (cos(heading) * halo).toFloat(), robot.y + (sin(heading) * halo).toFloat())
                drawLine(scheme.primary, robot, edge, strokeWidth = 2.4.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(scheme.primary, radius = 2.2.dp.toPx(), center = edge)
            } else {
                drawCircle(scheme.surfaceContainerLowest.copy(alpha = 0.95f), radius = robotR + 3.dp.toPx(), center = robot)
                drawCircle(scheme.primary, radius = robotR, center = robot)
                drawCircle(scheme.onPrimary.copy(alpha = 0.75f), radius = robotR * 0.36f, center = robot)
                val edge = Offset(robot.x + (cos(heading) * robotR * 1.35f).toFloat(), robot.y + (sin(heading) * robotR * 1.35f).toFloat())
                drawLine(scheme.primary, robot, edge, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(scheme.primary, radius = 2.2.dp.toPx(), center = edge)
            }

            // Edit preview
            val ds = dragStart
            val de = dragEnd
            if (ds != null && de != null && editTool != MapEditTool.None) {
                when (editTool) {
                    MapEditTool.Wall -> drawLine(scheme.primary, ds, de, strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round)
                    MapEditTool.NoGoZone -> {
                        val rect = MapRect(min(ds.x, de.x), min(ds.y, de.y), maxOf(ds.x, de.x), maxOf(ds.y, de.y))
                        drawRect(scheme.error.copy(alpha = 0.22f), topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height))
                        drawRect(scheme.error, topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height), style = Stroke(2.dp.toPx()))
                    }
                    MapEditTool.Carpet -> {
                        val rect = MapRect(min(ds.x, de.x), min(ds.y, de.y), maxOf(ds.x, de.x), maxOf(ds.y, de.y))
                        drawRect(scheme.tertiary.copy(alpha = 0.3f), topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height))
                        drawRect(scheme.tertiary, topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height), style = Stroke(2.dp.toPx()))
                    }
                    MapEditTool.NoMopZone -> {
                        val rect = MapRect(min(ds.x, de.x), min(ds.y, de.y), maxOf(ds.x, de.x), maxOf(ds.y, de.y))
                        drawRect(scheme.secondary.copy(alpha = 0.25f), topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height))
                        drawRect(scheme.secondary, topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height), style = Stroke(2.dp.toPx()))
                    }
                    MapEditTool.Zone -> {
                        val rect = MapRect(min(ds.x, de.x), min(ds.y, de.y), maxOf(ds.x, de.x), maxOf(ds.y, de.y))
                        drawRect(scheme.primary.copy(alpha = 0.25f), topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height))
                        drawRect(scheme.primary, topLeft = Offset(rect.left, rect.top), size = Size(rect.width, rect.height), style = Stroke(2.dp.toPx()))
                    }
                    MapEditTool.None, MapEditTool.Spot, MapEditTool.Furniture -> Unit
                }
            }
        }

        // In-canvas zoom controls
        if (showControls && interactive) Column(
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            FilledTonalIconButton(onClick = {
                zoom = (zoom * 1.25f).coerceAtMost(3.2f)
                val (lx, ly) = panLimit(canvasSize, zoom, padPx)
                panX = panX.coerceIn(-lx, lx); panY = panY.coerceIn(-ly, ly)
            }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "Zoom in")
            }
            FilledTonalIconButton(onClick = {
                zoom = (zoom / 1.25f).coerceAtLeast(1f)
                val (lx, ly) = panLimit(canvasSize, zoom, padPx)
                panX = panX.coerceIn(-lx, lx); panY = panY.coerceIn(-ly, ly)
                if (zoom == 1f) { panX = 0f; panY = 0f }
            }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.Remove, contentDescription = "Zoom out")
            }
            FilledTonalIconButton(onClick = { zoom = 1f; panX = 0f; panY = 0f }, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Rounded.CenterFocusStrong, contentDescription = "Reset map view")
            }
        }
    }
}

private fun pointInPolygon(p: MapPoint, polygon: List<MapPoint>): Boolean {
    if (polygon.size < 3) return false
    var inside = false
    var j = polygon.lastIndex
    for (i in polygon.indices) {
        val a = polygon[i]
        val b = polygon[j]
        val intersects = ((a.y > p.y) != (b.y > p.y)) && (p.x < (b.x - a.x) * (p.y - a.y) / ((b.y - a.y).takeIf { it != 0f } ?: 0.00001f) + a.x)
        if (intersects) inside = !inside
        j = i
    }
    return inside
}

private fun polygonCentroid(polygon: List<MapPoint>): MapPoint {
    if (polygon.isEmpty()) return MapPoint(0.5f, 0.5f)
    var cx = 0f
    var cy = 0f
    polygon.forEach { cx += it.x; cy += it.y }
    return MapPoint(cx / polygon.size, cy / polygon.size)
}

private suspend fun PointerInputScope.detectTwoFingerTransform(onGesture: (Offset, Float) -> Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            if (event.changes.count { it.pressed } >= 2) {
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                if (zoom != 1f || pan != Offset.Zero) {
                    onGesture(pan, zoom)
                    event.changes.forEach { it.consume() }
                }
            }
        } while (event.changes.any { it.pressed })
    }
}
