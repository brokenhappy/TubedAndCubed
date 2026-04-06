package com.woutwerkman.tubedandcubed.cube

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// Quaternion for 3D rotation
data class Quaternion(val w: Float, val x: Float, val y: Float, val z: Float) {
    operator fun times(q: Quaternion) = Quaternion(
        w * q.w - x * q.x - y * q.y - z * q.z,
        w * q.x + x * q.w + y * q.z - z * q.y,
        w * q.y - x * q.z + y * q.w + z * q.x,
        w * q.z + x * q.y - y * q.x + z * q.w,
    )

    fun rotate(px: Float, py: Float, pz: Float): FloatArray {
        val tx = 2f * (y * pz - z * py)
        val ty = 2f * (z * px - x * pz)
        val tz = 2f * (x * py - y * px)
        return floatArrayOf(
            px + w * tx + (y * tz - z * ty),
            py + w * ty + (z * tx - x * tz),
            pz + w * tz + (x * ty - y * tx),
        )
    }

    fun normalized(): Quaternion {
        val len = sqrt(w * w + x * x + y * y + z * z)
        if (len < 1e-6f) return IDENTITY
        return Quaternion(w / len, x / len, y / len, z / len)
    }

    companion object {
        val IDENTITY = Quaternion(1f, 0f, 0f, 0f)

        fun fromAxisAngle(ax: Float, ay: Float, az: Float, angleDeg: Float): Quaternion {
            val halfRad = angleDeg * (kotlin.math.PI.toFloat() / 360f)
            val s = sin(halfRad)
            return Quaternion(cos(halfRad), ax * s, ay * s, az * s)
        }
    }
}

val FACE_COLORS_3D = arrayOf(
    Color.White,                  // U = 0
    Color(0xFFB71234),            // R = 1 (Red)
    Color(0xFF009B48),            // F = 2 (Green)
    Color(0xFFFFD500),            // D = 3 (Yellow)
    Color(0xFFFF5800),            // L = 4 (Orange)
    Color(0xFF0046AD),            // B = 5 (Blue)
)

// Darker versions for depth shading
val FACE_COLORS_DARK = arrayOf(
    Color(0xFFDDDDDD),            // U
    Color(0xFF8B0A20),            // R
    Color(0xFF006830),            // F
    Color(0xFFBB9E00),            // D
    Color(0xFFBB4000),            // L
    Color(0xFF003080),            // B
)

private val BLACK = Color(0xFF1A1A1A)

// Default viewing angle: tilt to show U, F, R faces
// Rotate ~25° around X (tilt forward) then ~-35° around Z (turn right)
private val DEFAULT_VIEW_ROTATION = run {
    val rx = Quaternion.fromAxisAngle(1f, 0f, 0f, 25f)
    val rz = Quaternion.fromAxisAngle(0f, 0f, 1f, -35f)
    (rz * rx).normalized()
}

// GAN cube coordinate system: +X=R, +Y=B, +Z=U
// Camera looks from +Y direction (front of cube = -Y = F face)
// Screen: X = world X (right), Y = -world Z (up in world = up on screen)
// Depth: world Y (larger Y = further from camera)

// Face geometry: origin (row0,col0 corner), right vector (col+), down vector (row+)
private data class FaceDef(
    val ox: Float, val oy: Float, val oz: Float, // origin
    val rx: Float, val ry: Float, val rz: Float, // right (per column)
    val dx: Float, val dy: Float, val dz: Float, // down (per row)
)

private val FACE_DEFS = arrayOf(
    // U face (z=1.5): viewed from +Z, row0=back(+Y), col0=left(-X)
    FaceDef(-1.5f, 1.5f, 1.5f, 1f, 0f, 0f, 0f, -1f, 0f),
    // R face (x=1.5): viewed from +X, row0=top(+Z), col0=left(-Y=F side)
    FaceDef(1.5f, -1.5f, 1.5f, 0f, 1f, 0f, 0f, 0f, -1f),
    // F face (y=-1.5): viewed from -Y, row0=top(+Z), col0=left(-X)
    FaceDef(-1.5f, -1.5f, 1.5f, 1f, 0f, 0f, 0f, 0f, -1f),
    // D face (z=-1.5): viewed from -Z, row0=front(-Y), col0=left(-X)
    FaceDef(-1.5f, -1.5f, -1.5f, 1f, 0f, 0f, 0f, 1f, 0f),
    // L face (x=-1.5): viewed from -X, row0=top(+Z), col0=left(+Y=B side)
    FaceDef(-1.5f, 1.5f, 1.5f, 0f, -1f, 0f, 0f, 0f, -1f),
    // B face (y=1.5): viewed from +Y, row0=top(+Z), col0=left(+X=R side)
    FaceDef(1.5f, 1.5f, 1.5f, -1f, 0f, 0f, 0f, 0f, -1f),
)

// A projected quad (4 screen-space vertices + color)
private data class ProjectedQuad(
    val screenPoints: List<Offset>,
    val color: Color,
)

// A face group: one black background quad + 9 colored sticker quads, sorted as a unit
private data class FaceGroup(
    val depth: Float, // average depth of the face center, used for inter-face sorting
    val background: ProjectedQuad, // full-face black background
    val stickers: List<ProjectedQuad>, // 9 colored sticker quads
)

@Composable
fun Cube3DView(
    cubeState: CubeState,
    gyroQuaternion: FloatArray?, // [w, x, y, z] or null
    modifier: Modifier = Modifier,
) {
    val facelets = cubeState.toFacelets()
    var dragRotation by remember { mutableStateOf(Quaternion.IDENTITY) }
    var zoom by remember { mutableStateOf(0.75f) }
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    // Build final rotation quaternion
    val cubeQ = if (gyroQuaternion != null) {
        Quaternion(gyroQuaternion[0], gyroQuaternion[1], gyroQuaternion[2], gyroQuaternion[3])
            .normalized()
    } else {
        Quaternion.IDENTITY
    }
    val rotation = (dragRotation * DEFAULT_VIEW_ROTATION * cubeQ).normalized()

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .focusRequester(focusRequester)
            .focusable()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    when (event.key) {
                        Key.Equals, Key.Plus -> { zoom = (zoom * 1.1f).coerceAtMost(3f); true }
                        Key.Minus -> { zoom = (zoom / 1.1f).coerceAtLeast(0.3f); true }
                        else -> false
                    }
                } else false
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    // Drag → rotate
                    val sensitivity = 0.3f
                    val rz = Quaternion.fromAxisAngle(0f, 0f, 1f, pan.x * sensitivity)
                    val rx = Quaternion.fromAxisAngle(1f, 0f, 0f, pan.y * sensitivity)
                    dragRotation = (rz * rx * dragRotation).normalized()

                    // Pinch → zoom (mobile)
                    zoom = (zoom * gestureZoom).coerceIn(0.3f, 3f)
                }
            }
            .pointerInput(Unit) {
                // Scroll wheel → zoom (desktop)
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        if (event.type == PointerEventType.Scroll) {
                            val scrollY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                            zoom = (zoom * (1f - scrollY * 0.1f)).coerceIn(0.3f, 3f)
                            event.changes.forEach { it.consume() }
                        }
                    }
                }
            },
    ) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val scale = size.minDimension / 5.5f * zoom
        val cameraY = 12f

        val faceGroups = mutableListOf<FaceGroup>()

        for (face in 0..5) {
            val def = FACE_DEFS[face]

            // Compute face center depth for sorting
            val centerWorld = floatArrayOf(
                def.ox + def.rx * 1.5f + def.dx * 1.5f,
                def.oy + def.ry * 1.5f + def.dy * 1.5f,
                def.oz + def.rz * 1.5f + def.dz * 1.5f,
            )
            val (_, centerRy, _) = rotation.rotate(centerWorld[0], centerWorld[1], centerWorld[2])
            val faceDepth = centerRy + cameraY

            // Full-face black background (no inset)
            val background = projectQuad(def, 0f, 0f, 3f, 3f, rotation, cameraY, scale, cx, cy, BLACK)

            // 9 stickers (inset for gaps)
            val stickers = mutableListOf<ProjectedQuad>()
            for (row in 0..2) {
                for (col in 0..2) {
                    val faceletIdx = face * 9 + row * 3 + col
                    val colorIdx = facelets[faceletIdx]
                    stickers.add(
                        projectQuad(
                            def,
                            col + STICKER_INSET, row + STICKER_INSET,
                            1f - 2 * STICKER_INSET, 1f - 2 * STICKER_INSET,
                            rotation, cameraY, scale, cx, cy,
                            FACE_COLORS_3D[colorIdx],
                        )
                    )
                }
            }

            faceGroups.add(FaceGroup(faceDepth, background, stickers))
        }

        // Painter's algorithm: sort faces by depth (farthest first)
        faceGroups.sortByDescending { it.depth }

        // Draw each face: background first, then stickers on top
        for (group in faceGroups) {
            drawQuad(group.background)
            for (sticker in group.stickers) {
                drawQuad(sticker)
            }
        }
    }
}

private const val STICKER_INSET = 0.06f

private fun projectQuad(
    def: FaceDef,
    colStart: Float, rowStart: Float,
    colSpan: Float, rowSpan: Float,
    rotation: Quaternion,
    cameraY: Float,
    scale: Float,
    cx: Float, cy: Float,
    color: Color,
): ProjectedQuad {
    // 4 corners of the quad in face-local coordinates
    val corners = arrayOf(
        floatArrayOf(colStart, rowStart),
        floatArrayOf(colStart + colSpan, rowStart),
        floatArrayOf(colStart + colSpan, rowStart + rowSpan),
        floatArrayOf(colStart, rowStart + rowSpan),
    )

    val projected = mutableListOf<Offset>()

    for ((c, r) in corners) {
        val wx = def.ox + def.rx * c + def.dx * r
        val wy = def.oy + def.ry * c + def.dy * r
        val wz = def.oz + def.rz * c + def.dz * r

        val (rx, ry, rz) = rotation.rotate(wx, wy, wz)

        // Perspective projection: camera at (0, -cameraY, 0) looking in +Y
        val depth = ry + cameraY
        val projScale = scale * cameraY / depth

        projected.add(Offset(cx + rx * projScale, cy - rz * projScale))
    }

    return ProjectedQuad(projected, color)
}

private fun DrawScope.drawQuad(quad: ProjectedQuad) {
    if (quad.screenPoints.size < 3) return
    val path = Path().apply {
        moveTo(quad.screenPoints[0].x, quad.screenPoints[0].y)
        for (i in 1 until quad.screenPoints.size) {
            lineTo(quad.screenPoints[i].x, quad.screenPoints[i].y)
        }
        close()
    }
    drawPath(path, quad.color)
}

private operator fun FloatArray.component1() = this[0]
private operator fun FloatArray.component2() = this[1]
private operator fun FloatArray.component3() = this[2]
