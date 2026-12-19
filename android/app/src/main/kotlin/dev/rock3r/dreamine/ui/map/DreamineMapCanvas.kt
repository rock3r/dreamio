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
import androidx.compose.material3.ColorScheme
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
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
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
import dev.rock3r.dreamine.model.MapGeometry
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

private val LightFloorPalette = listOf(
    Color(0xFFDCE8E6), Color(0xFFE8E3F2), Color(0xFFF0E6D6), Color(0xFFD9E6F2),
    Color(0xFFE7EDE0), Color(0xFFF1E1DE), Color(0xFFE2ECEB), Color(0xFFEAE6EF), Color(0xFFE6E9DD),
)
private val LightFloorInkPalette = listOf(
    Color(0xFF284F4B), Color(0xFF46385F), Color(0xFF594526), Color(0xFF204661),
    Color(0xFF3B5124), Color(0xFF65322A), Color(0xFF294D4C), Color(0xFF473A56), Color(0xFF444E30),
)
private val DarkFloorPalette = listOf(
    Color(0xFF243B3C), Color(0xFF353044), Color(0xFF3F3728), Color(0xFF26374A),
    Color(0xFF2E3B2A), Color(0xFF43302E), Color(0xFF283F3E), Color(0xFF383243), Color(0xFF343A2C),
)
private val DarkFloorInkPalette = listOf(
    Color(0xFFA4E3DD), Color(0xFFCFC2F2), Color(0xFFE4CE9F), Color(0xFFA8D0F2),
    Color(0xFFC0DBA3), Color(0xFFEBC0B4), Color(0xFFA4DBD9), Color(0xFFD2C0E2), Color(0xFFD0D8AD),
)

private data class GeometryPaths(val floors: Map<Int, Path>)

private fun buildRunPath(runs: List<dev.rock3r.dreamine.model.MapRun>, width: Int, height: Int): Path {
    val path = Path()
    runs.forEach { run ->
        val left = run.x.toFloat() / width
        val right = (run.x + run.count).toFloat() / width
        val top = 1f - (run.y + 1).toFloat() / height
        val bottom = 1f - run.y.toFloat() / height
        // Tiny row overlap prevents hairline antialias seams between grid rows.
        path.addRect(Rect(left, top, right, (bottom + 0.0004f).coerceAtMost(1.0004f)))
    }
    return path
}

private fun buildGeometryPaths(geometry: MapGeometry): GeometryPaths = GeometryPaths(
    floors = geometry.floorRuns.mapValues { (_, runs) -> buildRunPath(runs, geometry.gridWidth, geometry.gridHeight) },
)

private fun DrawScope.drawGeometryPath(path: Path, t: MapTransform, color: Color) {
    clipRect(t.originX, t.originY, t.originX + t.width, t.originY + t.height) {
        translate(t.originX, t.originY) {
            scale(t.width, t.height, Offset.Zero) {
                drawPath(path, color)
            }
        }
    }
}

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
    val geometry = map.geometry
    val geometryPaths = remember(map.id, geometry) { geometry?.let { buildGeometryPaths(it) } }
    val usingRaster = mapImage != null && geometry == null
    val hasGeometry = geometry != null
    val darkSurface = scheme.surface.luminance() < 0.5f
    val floorPalette = if (darkSurface) DarkFloorPalette else LightFloorPalette
    val inkPalette = if (darkSurface) DarkFloorInkPalette else LightFloorInkPalette
    val wallColor = if (darkSurface) Color(0xFFA8C1BD).copy(alpha = 0.82f) else Color(0xFF536865).copy(alpha = 0.82f)
    val labelOutline = Color.White.copy(alpha = 0.96f)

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
                            val exactId = currentMap.geometry?.segmentAt(p.x, p.y)
                            val room = exactId?.let { id -> currentMap.rooms.firstOrNull { it.id == id } }
                                ?: currentMap.rooms.firstOrNull { pointInPolygon(p, it.polygon) }
                            room?.let { currentOnRoomTap(it.id) }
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
            drawRect(
                if (hasGeometry || mapImage != null) scheme.surfaceContainerLowest else scheme.surfaceContainerLow,
            )
            if (hasGeometry) {
                geometryPaths?.floors?.forEach { (id, path) ->
                    val roomIndex = map.rooms.indexOfFirst { it.id == id }.let { if (it >= 0) it else id }
                    drawGeometryPath(path, t, floorPalette[roomIndex % floorPalette.size])
                }
                selectedRoomIds.forEach { id ->
                    geometryPaths?.floors?.get(id)?.let { drawGeometryPath(it, t, scheme.primary.copy(alpha = 0.20f)) }
                }
                geometry.walls.forEach { wall ->
                    val a = t.toPx(wall.start)
                    val b = t.toPx(wall.end)
                    drawLine(
                        color = wallColor,
                        start = a,
                        end = b,
                        strokeWidth = (if (compact) 1.1.dp else 1.6.dp).toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            } else if (mapImage != null) {
                drawImage(
                    image = mapImage,
                    dstOffset = IntOffset(t.originX.roundToInt(), t.originY.roundToInt()),
                    dstSize = IntSize(t.width.roundToInt().coerceAtLeast(1), t.height.roundToInt().coerceAtLeast(1)),
                )
            } else {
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
            }

            // Rooms
            map.rooms.forEachIndexed { index, room ->
                val selected = room.id in selectedRoomIds
                if (usingRaster) {
                    if (selected) {
                        val c = t.toPx(room.labelPosition ?: polygonCentroid(room.polygon))
                        drawCircle(scheme.primary.copy(alpha = 0.88f), radius = 10.dp.toPx(), center = c)
                        drawCircle(scheme.onPrimary, radius = 3.5.dp.toPx(), center = c)
                    }
                    return@forEachIndexed
                }
                if (hasGeometry) return@forEachIndexed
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

            // Carpets are a very light wash; the dashed editing frame only appears while drawing rugs.
            if (!usingRaster) map.carpets.forEach { carpet ->
                val a = t.toPx(MapPoint(carpet.rect.left, carpet.rect.top))
                val b = t.toPx(MapPoint(carpet.rect.right, carpet.rect.bottom))
                val rectSize = Size(b.x - a.x, b.y - a.y)
                val editingCarpet = editTool == MapEditTool.Carpet
                drawRoundRect(
                    color = scheme.tertiary.copy(alpha = if (editingCarpet) 0.18f else 0.09f),
                    topLeft = a,
                    size = rectSize,
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
                if (editingCarpet) {
                    drawRoundRect(
                        color = scheme.tertiary.copy(alpha = 0.7f),
                        topLeft = a,
                        size = rectSize,
                        cornerRadius = CornerRadius(8.dp.toPx()),
                        style = Stroke(width = 1.3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(7f, 5f))),
                    )
                    if (!compact) {
                        val label = textMeasurer.measure(AnnotatedString(carpet.label), style = TextStyle(color = scheme.onTertiaryContainer, fontSize = 9.5.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                        if (label.size.width < rectSize.width - 6.dp.toPx()) {
                            drawText(label, topLeft = Offset(a.x + 5.dp.toPx(), b.y - label.size.height - 4.dp.toPx()))
                        }
                    }
                }
            }

            // No-mop zones
            if (!usingRaster) map.noMopZones.forEach { zone ->
                val a = t.toPx(MapPoint(zone.rect.left, zone.rect.top))
                val b = t.toPx(MapPoint(zone.rect.right, zone.rect.bottom))
                val sizeZ = Size(b.x - a.x, b.y - a.y)
                drawRoundRect(scheme.secondaryContainer.copy(alpha = 0.34f), topLeft = a, size = sizeZ, cornerRadius = CornerRadius(8.dp.toPx()))
                drawRoundRect(scheme.secondary, topLeft = a, size = sizeZ, cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(1.8.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 6f))))
                if (!compact) {
                    val label = textMeasurer.measure(AnnotatedString("No-mop"), style = TextStyle(color = scheme.onSecondaryContainer, fontSize = 9.5.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    drawRoundRect(scheme.secondaryContainer.copy(alpha = 0.95f), topLeft = Offset(a.x + 3.dp.toPx(), a.y + 3.dp.toPx()), size = Size(label.size.width + 8.dp.toPx(), label.size.height + 2.dp.toPx()), cornerRadius = CornerRadius(4.dp.toPx()))
                    drawText(label, topLeft = Offset(a.x + 7.dp.toPx(), a.y + 4.dp.toPx()))
                }
            }

            // No-go zones
            if (!usingRaster) map.noGoZones.forEach { zone ->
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
                    val label = textMeasurer.measure(AnnotatedString("No-go"), style = TextStyle(color = scheme.onErrorContainer, fontSize = 9.5.sp, fontWeight = FontWeight.Bold), maxLines = 1)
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
            if (!usingRaster) map.walls.forEach { wall ->
                val a = t.toPx(wall.start)
                val b = t.toPx(wall.end)
                drawLine(scheme.outline, a, b, strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
                drawLine(scheme.surfaceContainerLowest, a, b, strokeWidth = 1.4.dp.toPx(), cap = StrokeCap.Round)
            }

            // Furniture: only shown while placing/moving furniture so it never obscures room labels.
            if (editTool == MapEditTool.Furniture && !usingRaster) {
                map.furniture.forEach { item ->
                    val p = t.toPx(item.point)
                    val r = (if (compact) 4.dp.toPx() else 6.dp.toPx())
                    drawCircle(scheme.surfaceContainerLowest.copy(alpha = 0.92f), radius = r + 2f, center = p)
                    drawCircle(scheme.secondary.copy(alpha = 0.75f), radius = r, center = p)
                    drawCircle(scheme.onSecondary.copy(alpha = 0.55f), radius = r * 0.42f, center = p)
                    val label = textMeasurer.measure(AnnotatedString(item.label), style = TextStyle(color = scheme.onSurface, fontSize = 9.5.sp), maxLines = 1)
                    if (label.size.width < t.width * 0.28f) {
                        drawText(label, topLeft = Offset(p.x - label.size.width / 2f, p.y + r + 2.dp.toPx()))
                    }
                }
            }

            // Room labels are drawn as haloed type (no boxes) so the floor plan stays calm and readable.
            if (!usingRaster) {
                val robotPx = t.toPx(map.robotPosition)
                val placedLabels = mutableListOf<Rect>()
                val labelGap = 4.dp.toPx()
                fun collides(l: Float, top: Float, w: Float, h: Float): Boolean = placedLabels.any { o ->
                    l < o.right + labelGap && l + w > o.left - labelGap && top < o.bottom + labelGap && top + h > o.top - labelGap
                }
                fun DrawScope.drawHaloedText(layout: TextLayoutResult, halo: TextLayoutResult, x: Float, y: Float) {
                    val r = 1.25.dp.toPx()
                    drawText(halo, topLeft = Offset(x - r, y))
                    drawText(halo, topLeft = Offset(x + r, y))
                    drawText(halo, topLeft = Offset(x, y - r))
                    drawText(halo, topLeft = Offset(x, y + r))
                    drawText(halo, topLeft = Offset(x - r, y - r))
                    drawText(halo, topLeft = Offset(x + r, y - r))
                    drawText(halo, topLeft = Offset(x - r, y + r))
                    drawText(halo, topLeft = Offset(x + r, y + r))
                    drawText(layout, topLeft = Offset(x, y))
                }
                val haloColor = labelOutline
                val orderedRooms = map.rooms.sortedWith(
                    compareByDescending<Room> { it.id in selectedRoomIds }.thenByDescending { it.areaSqM },
                )
                orderedRooms.forEach { room ->
                    val selected = room.id in selectedRoomIds
                    val roomIndex = map.rooms.indexOfFirst { it.id == room.id }.let { if (it >= 0) it else room.id }
                    val roomInk = inkPalette[roomIndex % inkPalette.size]
                    val center = t.toPx(room.labelPosition ?: polygonCentroid(room.polygon))
                    val nearRobot = kotlin.math.hypot((center.x - robotPx.x).toDouble(), (center.y - robotPx.y).toDouble()) < 34.dp.toPx()
                    val labelCenter = if (nearRobot) Offset(center.x, center.y - 18.dp.toPx()) else center
                    val maxTextWidth = (t.width * 0.42f).toInt().coerceAtLeast(1)
                    val nameStyle = TextStyle(
                        color = roomInk,
                        fontSize = if (compact) 10.5.sp else 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    )
                    val nameLayout = textMeasurer.measure(
                        AnnotatedString(room.name),
                        style = nameStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = maxTextWidth),
                    )
                    val nameHalo = textMeasurer.measure(
                        AnnotatedString(room.name),
                        style = nameStyle.copy(color = haloColor),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        constraints = Constraints(maxWidth = maxTextWidth),
                    )
                    val areaStyle = TextStyle(
                        color = roomInk.copy(alpha = 0.82f),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    val areaLayout = if (!compact) textMeasurer.measure(
                        AnnotatedString("%.1f m²".format(room.areaSqM)),
                        style = areaStyle,
                        maxLines = 1,
                        constraints = Constraints(maxWidth = maxTextWidth),
                    ) else null
                    val areaHalo = if (areaLayout != null && !compact) textMeasurer.measure(
                        AnnotatedString("%.1f m²".format(room.areaSqM)),
                        style = areaStyle.copy(color = haloColor),
                        maxLines = 1,
                        constraints = Constraints(maxWidth = maxTextWidth),
                    ) else null
                    val contentW = maxOf(nameLayout.size.width, areaLayout?.size?.width ?: 0).toFloat()
                    val blockW = contentW + 14.dp.toPx()
                    val blockH = nameLayout.size.height.toFloat() + (areaLayout?.size?.height ?: 0) + 6.dp.toPx()
                    val minLeft = t.originX + 2.dp.toPx()
                    val maxLeft = (t.originX + t.width - blockW - 2.dp.toPx()).coerceAtLeast(minLeft)
                    val minTop = t.originY + 2.dp.toPx()
                    val maxTop = (t.originY + t.height - blockH - 2.dp.toPx()).coerceAtLeast(minTop)
                    val baseLeft = (labelCenter.x - blockW / 2f).coerceIn(minLeft, maxLeft)
                    val baseTop = (labelCenter.y - blockH / 2f).coerceIn(minTop, maxTop)
                    val stepY = blockH + 4.dp.toPx()
                    val stepX = 18.dp.toPx()
                    val offsets = listOf(
                        0f to 0f,
                        0f to stepY, 0f to -stepY,
                        stepX to 0f, -stepX to 0f,
                        0f to stepY * 2, 0f to -stepY * 2,
                        stepX to stepY, -stepX to stepY,
                        stepX to -stepY, -stepX to -stepY,
                    )
                    var chosen: Pair<Float, Float>? = null
                    for ((dx, dy) in offsets) {
                        val l = (baseLeft + dx).coerceIn(minLeft, maxLeft)
                        val top = (baseTop + dy).coerceIn(minTop, maxTop)
                        if (!collides(l, top, blockW, blockH)) {
                            chosen = l to top
                            break
                        }
                    }
                    if (chosen == null) return@forEach
                    val left = chosen.first
                    val top = chosen.second
                    placedLabels += Rect(left, top, left + blockW, top + blockH)
                    val nameX = left + (blockW - nameLayout.size.width) / 2f
                    val nameY = top + 2.dp.toPx()
                    drawHaloedText(nameLayout, nameHalo, nameX, nameY)
                    if (areaLayout != null && areaHalo != null) {
                        val areaX = left + (blockW - areaLayout.size.width) / 2f
                        drawHaloedText(areaLayout, areaHalo, areaX, nameY + nameLayout.size.height - 1.dp.toPx())
                    }
                    if (selected) {
                        val lineW = minOf(contentW, 28.dp.toPx())
                        drawRoundRect(
                            color = roomInk,
                            topLeft = Offset(left + (blockW - lineW) / 2f, top + blockH - 1.dp.toPx()),
                            size = Size(lineW, 2.dp.toPx()),
                            cornerRadius = CornerRadius(1.dp.toPx()),
                        )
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
                val label = textMeasurer.measure(AnnotatedString("Zone clean"), style = TextStyle(color = scheme.onPrimaryContainer, fontSize = 9.5.sp, fontWeight = FontWeight.Bold), maxLines = 1)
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
            if (!usingRaster) {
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
                    val label = textMeasurer.measure(AnnotatedString("Dock"), style = TextStyle(color = scheme.onSurface, fontSize = 9.5.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    drawText(label, topLeft = Offset(dock.x - label.size.width / 2f, dock.y + dockSize.height / 2f + 2.dp.toPx()))
                }
            }

            // Robot — a bespoke top-down bot with a clear direction nose and lidar turret.
            val robot = t.toPx(MapPoint(robotX, robotY))
            val robotR = if (compact) 9.dp.toPx() else 14.dp.toPx()
            drawRobotMarker(
                robot = robot,
                headingDeg = robotHeading,
                radius = robotR,
                scheme = scheme,
                findRobotActive = findRobotActive,
                pulse = pulse,
                reduceMotion = reduceMotion,
            )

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

private fun DrawScope.drawRobotMarker(
    robot: Offset,
    headingDeg: Float,
    radius: Float,
    scheme: ColorScheme,
    findRobotActive: Boolean,
    pulse: Float,
    reduceMotion: Boolean,
) {
    if (findRobotActive) {
        drawCircle(scheme.primary.copy(alpha = 0.14f), radius = radius * 3.3f, center = robot)
        drawCircle(scheme.primary.copy(alpha = 0.25f), radius = radius * 2.2f, center = robot, style = Stroke(1.5.dp.toPx()))
        if (!reduceMotion) {
            drawCircle(
                color = scheme.primary.copy(alpha = (1f - pulse) * 0.45f),
                radius = radius * (2.4f + pulse * 3.2f),
                center = robot,
                style = Stroke(2.dp.toPx()),
            )
        }
    }
    val body = scheme.primary
    val halo = scheme.surfaceContainerLowest
    val highlight = scheme.onPrimary
    rotate(degrees = headingDeg, pivot = robot) {
        // Soft forward sensor beam.
        val beam = Path().apply {
            moveTo(robot.x + radius * 0.45f, robot.y)
            lineTo(robot.x + radius * 2.35f, robot.y - radius * 0.92f)
            lineTo(robot.x + radius * 2.35f, robot.y + radius * 0.92f)
            close()
        }
        drawPath(beam, body.copy(alpha = 0.13f))
        // Nose halo underlay, then chassis + wedge nose.
        val noseHalo = Path().apply {
            moveTo(robot.x + radius * 0.1f, robot.y - radius * 0.64f)
            lineTo(robot.x + radius * 1.58f, robot.y)
            lineTo(robot.x + radius * 0.1f, robot.y + radius * 0.64f)
            close()
        }
        drawCircle(halo, radius = radius + 2.6.dp.toPx(), center = robot)
        drawPath(noseHalo, halo)
        drawCircle(body, radius = radius, center = robot)
        val nose = Path().apply {
            moveTo(robot.x + radius * 0.15f, robot.y - radius * 0.58f)
            lineTo(robot.x + radius * 1.42f, robot.y)
            lineTo(robot.x + radius * 0.15f, robot.y + radius * 0.58f)
            close()
        }
        drawPath(nose, body)
        // Glossy top-left highlight.
        drawArc(
            color = highlight.copy(alpha = 0.32f),
            startAngle = -155f,
            sweepAngle = 74f,
            useCenter = false,
            topLeft = Offset(robot.x - radius * 0.72f, robot.y - radius * 0.72f),
            size = Size(radius * 1.44f, radius * 1.44f),
            style = Stroke(width = radius * 0.16f, cap = StrokeCap.Round),
        )
        // Front bumper sensors.
        drawCircle(halo.copy(alpha = 0.9f), radius = radius * 0.13f, center = Offset(robot.x + radius * 0.62f, robot.y - radius * 0.32f))
        drawCircle(halo.copy(alpha = 0.9f), radius = radius * 0.13f, center = Offset(robot.x + radius * 0.62f, robot.y + radius * 0.32f))
        // LiDAR turret.
        drawCircle(halo, radius = radius * 0.44f, center = robot)
        drawCircle(body, radius = radius * 0.23f, center = robot)
        drawCircle(highlight.copy(alpha = 0.9f), radius = radius * 0.08f, center = Offset(robot.x - radius * 0.07f, robot.y - radius * 0.09f))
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
