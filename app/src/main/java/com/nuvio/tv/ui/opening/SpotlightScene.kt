package com.nuvio.tv.ui.opening

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.GLES20
import android.opengl.GLUtils
import com.nuvio.tv.ui.opening.SpotlightTimeline.Height
import com.nuvio.tv.ui.opening.SpotlightTimeline.Width
import com.nuvio.tv.ui.opening.SpotlightTimeline.mix
import com.nuvio.tv.ui.opening.SpotlightTimeline.part
import com.nuvio.tv.ui.opening.SpotlightTimeline.soon
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/** The small soft pictures the show is made of, and its dust. Made once, on any thread. */
internal class SpotlightPictures(val logo: Bitmap) {
    class Mote(val x: Float, val y: Float, val size: Float, val phase: Float, val speed: Float)
    private class Colour(val r: Int, val g: Int, val b: Int)

    private val near = listOf(Colour(255, 226, 190), Colour(255, 205, 120))
    private val far = listOf(Colour(240, 70, 90), Colour(255, 150, 60))
    val beams = List(2) { i ->
        picture(64, 128) { x, y ->
            val half = 0.05f + 0.88f * y
            val edge = ((half - abs(x * 2 - 1)) / (0.04f + 0.16f * y)).coerceIn(0f, 1f)
            val alpha = mix(0.42f, 0.07f, y) * edge * edge * (3 - 2 * edge) * (1 - part(y, 0.93f, 1f))
            colour(alpha, mix(near[i].r.toFloat(), far[i].r.toFloat(), y).toInt(), mix(near[i].g.toFloat(), far[i].g.toFloat(), y).toInt(), mix(near[i].b.toFloat(), far[i].b.toFloat(), y).toInt())
        }
    }
    val pools = List(2) { i ->
        round { r -> colour(if (r < 0.72f) mix(0.42f, 0.26f, r / 0.72f) else mix(0.26f, 0f, part(r, 0.72f, 1f)), far[i].r, far[i].g, far[i].b) }
    }
    val hole = round { r -> colour(1 - part(r, 0.72f, 1f), 0, 0, 0) }
    val ring = round { r -> colour(if (r < 0.88f) part(r, 0.57f, 0.88f) else 1 - part(r, 0.88f, 1f), 255, 200, 130) }
    val white: Bitmap = Bitmap.createBitmap(intArrayOf(Color.WHITE), 1, 1, Bitmap.Config.ARGB_8888)
    val motes = buildList {
        var seed = 7L
        fun chance(): Float { seed = (seed * 16807) % 2147483647; return seed / 2147483647f }
        repeat(MoteCount) { add(Mote(chance() * Width, chance() * Height, chance() * 2 + 1, chance() * 6.28f, chance() * 0.7f + 0.3f)) }
    }

    private fun round(paint: (Float) -> Int): Bitmap = picture(RoundSize, RoundSize) { x, y -> paint(hypot(x * 2 - 1, y * 2 - 1)) }

    private inline fun picture(width: Int, height: Int, paint: (Float, Float) -> Int): Bitmap {
        val points = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) points[y * width + x] = paint((x + 0.5f) / width, (y + 0.5f) / height)
        return Bitmap.createBitmap(points, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun colour(alpha: Float, r: Int, g: Int, b: Int): Int = Color.argb((alpha.coerceIn(0f, 1f) * 255).roundToInt(), r, g, b)

    private companion object {
        const val RoundSize = 128
        const val MoteCount = 48
    }
}

/**
 * Draws the spotlights with OpenGL, on a surface whose context is current. Android's own canvas would share its drawing
 * thread with the app's pages, and those are being put together just then: on a small Fire TV Stick the lights jumped.
 * The page behind shows through the hole the light opens in the stage.
 */
internal class SpotlightScene(private val pictures: SpotlightPictures) {
    private val sprite = program(
        "attribute vec2 at; uniform vec3 across; uniform vec3 down; varying vec2 place;" +
            "void main(){ place = at; gl_Position = vec4(dot(across, vec3(at, 1.0)), dot(down, vec3(at, 1.0)), 0.0, 1.0); }",
        "precision mediump float; uniform sampler2D picture; uniform vec4 tint; varying vec2 place;" +
            "void main(){ gl_FragColor = texture2D(picture, place) * tint; }"
    )
    private val across = GLES20.glGetUniformLocation(sprite, "across")
    private val down = GLES20.glGetUniformLocation(sprite, "down")
    private val tint = GLES20.glGetUniformLocation(sprite, "tint")

    /** The name is there only where light falls on it. [spots] holds both middles, [lamps] how bright each light is. */
    private val sign = program(
        "attribute vec2 at; uniform vec4 box; uniform vec4 spots; uniform vec2 size; varying vec2 place; varying vec2 one; varying vec2 two;" +
            "void main(){ place = at; vec2 on = box.xy + at * box.zw; one = (on - spots.xy) / size; two = (on - spots.zw) / size;" +
            "gl_Position = vec4(on.x / 960.0 - 1.0, 1.0 - on.y / 540.0, 0.0, 1.0); }",
        "precision mediump float; uniform sampler2D picture; uniform vec2 lamps; uniform float strong; varying vec2 place; varying vec2 one; varying vec2 two;" +
            "float dark(vec2 spot, float lamp){ return 1.0 - lamp * clamp((1.0 - length(spot)) * 5.0, 0.0, 1.0); }" +
            "void main(){ gl_FragColor = texture2D(picture, place) * ((1.0 - dark(one, lamps.x) * dark(two, lamps.y)) * strong); }"
    )
    private val signBox = GLES20.glGetUniformLocation(sign, "box")
    private val signSpots = GLES20.glGetUniformLocation(sign, "spots")
    private val signSize = GLES20.glGetUniformLocation(sign, "size")
    private val signLamps = GLES20.glGetUniformLocation(sign, "lamps")
    private val signStrong = GLES20.glGetUniformLocation(sign, "strong")

    private val beams = pictures.beams.map(::texture)
    private val pools = pictures.pools.map(::texture)
    private val hole = texture(pictures.hole)
    private val ring = texture(pictures.ring)
    private val white = texture(pictures.white)
    private val logo = texture(pictures.logo)

    /** OpenGL reads it at every draw, so it has to stay. */
    private val corners = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f))
        position(0)
    }

    init {
        GLES20.glEnableVertexAttribArray(0)
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, corners)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glDisable(GLES20.GL_DEPTH_TEST)
        val error = GLES20.glGetError()
        check(error == GLES20.GL_NO_ERROR) { "OpenGL $error" }
    }

    /** [since] the start and [opened] since the light began to widen, in seconds; [strength] fades the whole show. */
    fun draw(width: Int, height: Int, since: Float, opened: Float, strength: Float = 1f) {
        val t = SpotlightTimeline.clock(since, opened)
        val first = SpotlightTimeline.spot(0, t)
        val second = SpotlightTimeline.spot(1, t)
        val firstLamp = SpotlightTimeline.lamp(0, t)
        val secondLamp = SpotlightTimeline.lamp(1, t)
        val size = SpotlightTimeline.size(t)
        val lights = SpotlightTimeline.lights(t)
        GLES20.glViewport(0, 0, width, height)
        GLES20.glClearColor(8 / 255f, 6 / 255f, 10 / 255f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(sprite)
        if (lights > 0f) {
            adding()
            shine(0, first, size, firstLamp * lights)
            shine(1, second, size, secondLamp * lights)
            drift(since, first, second, firstLamp, secondLamp, size, lights)
        }
        val name = SpotlightTimeline.name(t)
        if (name > 0f) name(since, first, second, firstLamp, secondLamp, size, name)
        val open = SpotlightTimeline.open(t)
        if (open > 0f) {
            GLES20.glUseProgram(sprite)
            val r = SpotlightTimeline.openRadius(open)
            GLES20.glBlendFunc(GLES20.GL_ZERO, GLES20.GL_ONE_MINUS_SRC_ALPHA)
            box(hole, Width / 2, Height / 2, r, r, soon(part(t, 1.98f, 2.25f)))
            adding()
            box(ring, Width / 2, Height / 2, r * 1.05f, r * 1.05f, (1 - open) * 0.5f * part(t, 1.98f, 2.1f))
        }
        if (strength < 1f) {
            GLES20.glUseProgram(sprite)
            GLES20.glBlendFunc(GLES20.GL_ZERO, GLES20.GL_SRC_ALPHA)
            box(white, Width / 2, Height / 2, Width / 2, Height / 2, strength.coerceAtLeast(0f))
        }
    }

    private fun adding() = GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)

    private fun shine(i: Int, spot: Spot, size: Float, strong: Float) {
        if (strong <= 0f) return
        val from = Lamps[i]
        val dx = spot.x - from.x
        val dy = spot.y - from.y
        val long = hypot(dx, dy)
        val wide = size * 1.64f
        // The picture's right goes across the beam, its bottom along it.
        val rx = dy / long * wide
        val ry = -dx / long * wide
        quad(beams[i], from.x - rx / 2, from.y - ry / 2, rx, ry, dx, dy, strong, strong, strong, strong)
        box(pools[i], spot.x, spot.y, size, size * Flat, strong)
    }

    /** Dust in the air, seen only where a beam passes. */
    private fun drift(since: Float, first: Spot, second: Spot, firstLamp: Float, secondLamp: Float, size: Float, lights: Float) {
        fun lit(i: Int, spot: Spot, lamp: Float, x: Float, y: Float): Float {
            if (y >= spot.y + size * 0.6f) return 0f
            val along = part(y, Lamps[i].y, spot.y)
            return lamp * max(0f, 1 - abs(x - mix(Lamps[i].x, spot.x, along)) / mix(16f, size * 0.9f, along))
        }
        for (mote in pictures.motes) {
            val x = (mote.x + since * 22 * mote.speed) % Width
            val y = mote.y + sin(since * 1.3f + mote.phase) * 14
            val bright = lit(0, first, firstLamp, x, y) + lit(1, second, secondLamp, x, y)
            if (bright <= 0f) continue
            val a = min(0.55f, bright * 0.42f) * lights
            quad(white, x - mote.size, y - mote.size, mote.size * 2, 0f, 0f, mote.size * 2, a, a * 0.92f, a * 0.82f, a)
        }
    }

    private fun name(since: Float, first: Spot, second: Spot, firstLamp: Float, secondLamp: Float, size: Float, strong: Float) {
        val w = LogoWidth * (1 + 0.03f * min(since, 4f))
        val h = w * pictures.logo.height / pictures.logo.width
        GLES20.glUseProgram(sign)
        GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, logo)
        GLES20.glUniform4f(signBox, (Width - w) / 2, (Height - h) / 2, w, h)
        GLES20.glUniform4f(signSpots, first.x, first.y, second.x, second.y)
        GLES20.glUniform2f(signSize, size, size * Flat)
        GLES20.glUniform2f(signLamps, firstLamp, secondLamp)
        GLES20.glUniform1f(signStrong, strong)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun box(picture: Int, x: Float, y: Float, halfWidth: Float, halfHeight: Float, strong: Float) =
        quad(picture, x - halfWidth, y - halfHeight, halfWidth * 2, 0f, 0f, halfHeight * 2, strong, strong, strong, strong)

    /** A picture from its top left corner, with where its right and its bottom go, on the 1920 x 1080 stage. */
    private fun quad(picture: Int, x: Float, y: Float, rightX: Float, rightY: Float, downX: Float, downY: Float, r: Float, g: Float, b: Float, a: Float) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, picture)
        GLES20.glUniform3f(across, rightX * 2 / Width, downX * 2 / Width, x * 2 / Width - 1)
        GLES20.glUniform3f(down, -rightY * 2 / Height, -downY * 2 / Height, 1 - y * 2 / Height)
        GLES20.glUniform4f(tint, r, g, b, a)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun texture(picture: Bitmap): Int {
        val id = IntArray(1)
        GLES20.glGenTextures(1, id, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0])
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, picture, 0)
        return id[0]
    }

    private fun program(vertex: String, fragment: String): Int {
        val program = GLES20.glCreateProgram()
        for ((kind, source) in listOf(GLES20.GL_VERTEX_SHADER to vertex, GLES20.GL_FRAGMENT_SHADER to fragment)) {
            val shader = GLES20.glCreateShader(kind)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            GLES20.glAttachShader(program, shader)
        }
        GLES20.glBindAttribLocation(program, 0, "at")
        GLES20.glLinkProgram(program)
        val linked = IntArray(1)
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linked, 0)
        check(linked[0] == GLES20.GL_TRUE) { "not linked: ${GLES20.glGetProgramInfoLog(program)}" }
        return program
    }

    private companion object {
        const val Flat = 0.68f
        const val LogoWidth = 882f
        val Lamps = listOf(Spot(260f, -120f), Spot(1660f, -120f))
    }
}
