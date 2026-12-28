package com.airbridge.relay.ui.fluid

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.view.Surface
import androidx.annotation.RawRes
import com.airbridge.relay.R
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

private class Program(vertex: String, fragment: String) {
    val id: Int
    private val uniforms = mutableMapOf<String, Int>()
    init {
        val vert = shader(GL_VERTEX_SHADER, vertex)
        var frag = 0
        var program = 0
        try {
            frag = shader(GL_FRAGMENT_SHADER, fragment)
            program = glCreateProgram()
            glAttachShader(program, vert)
            glAttachShader(program, frag)
            glLinkProgram(program)
            val linked = IntArray(1)
            glGetProgramiv(program, GL_LINK_STATUS, linked, 0)
            check(linked[0] != 0) { glGetProgramInfoLog(program) }
            id = program
        } catch (failure: RuntimeException) {
            if (program != 0) glDeleteProgram(program)
            throw failure
        } finally {
            glDeleteShader(vert)
            if (frag != 0) glDeleteShader(frag)
        }
    }

    private fun shader(type: Int, source: String): Int {
        val result = glCreateShader(type)
        glShaderSource(result, source)
        glCompileShader(result)
        val compiled = IntArray(1)
        glGetShaderiv(result, GL_COMPILE_STATUS, compiled, 0)
        if (compiled[0] == 0) {
            val log = glGetShaderInfoLog(result)
            glDeleteShader(result)
            error("Shader compile: $log")
        }
        return result
    }

    private fun location(name: String) = uniforms.getOrPut(name) { glGetUniformLocation(id, name) }
    fun use() = glUseProgram(id)
    fun f(name: String, value: Float) = glUniform1f(location(name), value)
    fun floats(name: String, values: FloatArray) = glUniform1fv(location(name), values.size, values, 0)
    fun v2(name: String, x: Float, y: Float) = glUniform2f(location(name), x, y)
    fun v3(name: String, x: Float, y: Float, z: Float) = glUniform3f(location(name), x, y, z)
    fun v4(name: String, x: Float, y: Float, z: Float, w: Float) = glUniform4f(location(name), x, y, z, w)
    fun tex(name: String, unit: Int, texture: Int) {
        glActiveTexture(GL_TEXTURE0 + unit)
        glBindTexture(GL_TEXTURE_2D, texture)
        glUniform1i(location(name), unit)
    }
    fun close() = glDeleteProgram(id)
}

private class PingPong(size: Int, initialDye: Float) {
    private val textures = IntArray(2)
    private val framebuffers = IntArray(2)
    private var front = 0
    val texture get() = textures[front]
    val target get() = framebuffers[1 - front]
    fun swap() { front = 1 - front }

    init {
        glGenTextures(2, textures, 0)
        glGenFramebuffers(2, framebuffers, 0)
        try {
            for (i in 0..1) {
                glBindTexture(GL_TEXTURE_2D, textures[i])
                textureParameters()
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, size, size, 0, GL_RGBA, GL_HALF_FLOAT, null)
                glBindFramebuffer(GL_FRAMEBUFFER, framebuffers[i])
                glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, textures[i], 0)
                check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) {
                    "Floating point render targets unsupported"
                }
                glViewport(0, 0, size, size)
                glClearColor(0f, 0f, initialDye, 1f)
                glClear(GL_COLOR_BUFFER_BIT)
            }
        } catch (failure: RuntimeException) {
            close()
            throw failure
        } finally {
            glBindFramebuffer(GL_FRAMEBUFFER, 0)
        }
    }

    fun close() {
        glDeleteFramebuffers(2, framebuffers, 0)
        glDeleteTextures(2, textures, 0)
    }
}

private fun textureParameters() {
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
}

internal class FluidRenderer(
    context: Context,
    texture: SurfaceTexture,
    initialSize: Int
) {
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private val window = Surface(texture)
    private val programs = mutableListOf<Program>()
    private lateinit var advect: Program
    private lateinit var pressureProgram: Program
    private lateinit var project: Program
    private lateinit var glass: Program
    private var field: PingPong? = null
    private var pressure: PingPong? = null
    private var size = initialSize
    private var iterations = 9
    private var backgroundTexture = 0
    private var vao = 0
    private var background: Bitmap? = null
    private val viewportWidth = IntArray(1)
    private val viewportHeight = IntArray(1)
    private var clock = 0f
    private var pulse = 1f
    private var lastMessage = 0L
    private var initializedMessage = false
    private var simulationDebt = 0f
    private var pressureShape = 0f
    private var stretchX = 0f
    private var stretchY = 0f
    private var dragX = 0f
    private var dragY = 0f
    private var previousTouch = FluidTouch()
    private val liquid = LiquidSurface()
    val isAnimating get() = pulse < 1f || pressureShape > .02f || abs(stretchX) + abs(stretchY) > .02f || liquid.moving

    init {
        try {
            setupEgl()
            val vertex = source(context, R.raw.qfluid_vertex)
            advect = createProgram(vertex, source(context, R.raw.qfluid_advect))
            pressureProgram = createProgram(vertex, source(context, R.raw.qfluid_pressure))
            project = createProgram(vertex, source(context, R.raw.qfluid_project))
            glass = createProgram(vertex, source(context, R.raw.qfluid_glass))
            val ids = IntArray(1)
            glGenVertexArrays(1, ids, 0)
            vao = ids[0]
            glBindVertexArray(vao)
            glGenTextures(1, ids, 0)
            backgroundTexture = ids[0]
            glBindTexture(GL_TEXTURE_2D, backgroundTexture)
            textureParameters()
            // Complete the texture even without a user wallpaper.
            val white = ByteBuffer.allocateDirect(4).put(byteArrayOf(-1, -1, -1, -1))
            white.position(0)
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, white)
            allocateFields()
            glDisable(GL_BLEND)
            glDisable(GL_DEPTH_TEST)
            glDisable(GL_DITHER)
            check(glGetError() == GL_NO_ERROR) { "Unable to create fluid resources" }
        } catch (failure: RuntimeException) {
            close()
            throw failure
        }
    }

    private fun source(context: Context, @RawRes id: Int) =
        context.resources.openRawResource(id).bufferedReader().use { it.readText() }

    private fun createProgram(vertex: String, fragment: String) =
        Program(vertex, fragment).also { programs.add(it) }

    private fun setupEgl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY)
        val versions = IntArray(2)
        check(EGL14.eglInitialize(display, versions, 0, versions, 1))
        val attrs = intArrayOf(EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_RENDERABLE_TYPE, 0x40, EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, 1, count, 0) && count[0] > 0)
        val config = requireNotNull(configs[0])
        eglContext = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(eglContext != EGL14.EGL_NO_CONTEXT)
        eglSurface = EGL14.eglCreateWindowSurface(display, config, window, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE)
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext))
        EGL14.eglSwapInterval(display, 1)
    }

    private fun allocateFields() {
        field = PingPong(size, .32f)
        pressure = PingPong(size, 0f)
    }

    fun reduceQuality() {
        iterations = 6
        if (size > 96) {
            field?.close()
            pressure?.close()
            field = null
            pressure = null
            size = if (size > 128) 128 else 96
            allocateFields()
        }
    }

    private fun step(dt: Float, status: FluidStatus, input: FluidTouch) {
        val velocity = requireNotNull(field)
        val p = requireNotNull(pressure)
        val cell = 1f / size
        glViewport(0, 0, size, size)
        glBindFramebuffer(GL_FRAMEBUFFER, velocity.target)
        advect.use()
        advect.tex("uField", 0, velocity.texture)
        advect.f("uDt", dt)
        advect.f("uCell", cell)
        advect.f("uTime", clock)
        advect.f("uEnergy", status.energy)
        advect.f("uPulse", pulse)
        advect.v4("uTouch", input.x, input.y, if (input.down) 1f else 0f, pressureShape)
        advect.v2("uDrag", dragX, dragY)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        velocity.swap()

        pressureProgram.use()
        pressureProgram.tex("uField", 0, velocity.texture)
        pressureProgram.f("uCell", cell)
        repeat(iterations) {
            glBindFramebuffer(GL_FRAMEBUFFER, p.target)
            pressureProgram.tex("uPressure", 1, p.texture)
            glDrawArrays(GL_TRIANGLES, 0, 3)
            p.swap()
        }

        glBindFramebuffer(GL_FRAMEBUFFER, velocity.target)
        project.use()
        project.tex("uField", 0, velocity.texture)
        project.tex("uPressure", 1, p.texture)
        project.f("uCell", cell)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        velocity.swap()
    }

    private fun wallpaper(scene: FluidScene) {
        val image = scene.background?.takeUnless { it.isRecycled }
        // Upload only one bounded bitmap when the user changes the background.
        if (background !== image) {
            background = image
            if (image != null) {
                glBindTexture(GL_TEXTURE_2D, backgroundTexture)
                GLUtils.texImage2D(GL_TEXTURE_2D, 0, image, 0)
            }
        }
        val b = background
        glass.f("uBackgroundOn", if (b != null) 1f else 0f)
        if (b == null) {
            glass.v4("uWallpaperMap", 0f, 0f, 1f, 1f)
        } else {
            // This is the shared, fitted backdrop cached by QWallpaperHost.
            glass.v4("uWallpaperMap",
                scene.left / scene.screenWidth, scene.top / scene.screenHeight,
                scene.width / scene.screenWidth, scene.height / scene.screenHeight)
        }
    }

    fun render(scene: FluidScene, input: FluidTouch, dt: Float) {
        if (initializedMessage && scene.messageId > lastMessage) {
            pulse = 0f
            liquid.disturb(.5f, 1.10f)
        }
        if (scene.messageId >= 0L) {
            lastMessage = scene.messageId
            initializedMessage = true
        }
        pulse = min(1f, pulse + dt * .8f)
        clock += dt
        val settle = 1f - exp(-dt * if (input.down) 19f else 8f)
        pressureShape += ((if (input.down) 1f else 0f) - pressureShape) * settle
        if (previousTouch != input) {
            dragX = (input.dx * 13f).coerceIn(-1f, 1f)
            dragY = (input.dy * 13f).coerceIn(-1f, 1f)
            if (input.down) {
                val contact = (input.x - .5f) / .835f + .5f
                val force = if (!previousTouch.down) .45f else (input.dy * 4f).coerceIn(-.55f, .55f)
                val horizontal = (input.dx * 4.5f).coerceIn(-.50f, .50f)
                if (abs(force) + abs(horizontal) > .01f) liquid.disturb(contact, force, horizontal)
            }
            previousTouch = input
        }
        val dragDecay = exp(-dt * 12f)
        dragX *= dragDecay
        dragY *= dragDecay
        stretchX += (dragX - stretchX) * settle
        stretchY += (dragY - stretchY) * settle
        liquid.advance(dt, dragX, scene.status.energy, clock)

        // High-refresh devices render the glass between fixed fluid steps.
        simulationDebt += dt
        val tick = when {
            input.down || isAnimating -> 1f / 60f
            scene.status == FluidStatus.PAUSED -> 1f / 24f
            scene.status == FluidStatus.ERROR -> 1f / 40f
            else -> 1f / 30f
        }
        var steps = 0
        while (simulationDebt >= tick && steps < 2) {
            step(tick, scene.status, input)
            simulationDebt -= tick
            steps++
        }
        simulationDebt = min(simulationDebt, tick)

        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        check(EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_WIDTH, viewportWidth, 0))
        check(EGL14.eglQuerySurface(display, eglSurface, EGL14.EGL_HEIGHT, viewportHeight, 0))
        glViewport(0, 0, viewportWidth[0], viewportHeight[0])
        glass.use()
        glass.tex("uField", 0, requireNotNull(field).texture)
        glActiveTexture(GL_TEXTURE1)
        wallpaper(scene)
        glass.tex("uBackground", 1, backgroundTexture)
        val tint = scene.status.tint
        glass.v3("uColor", tint.red, tint.green, tint.blue)
        glass.f("uTime", clock)
        glass.f("uEnergy", scene.status.energy)
        glass.f("uPulse", pulse)
        glass.f("uShape", pressureShape)
        glass.f("uLight", if (scene.light) 1f else 0f)
        glass.f("uLevel", LiquidSurface.LEVEL)
        glass.floats("uSurface[0]", liquid.heights)
        glass.v4("uTouch", input.x, input.y, if (input.down) 1f else 0f, 0f)
        glass.v2("uStretch", stretchX, stretchY)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        check(EGL14.eglSwapBuffers(display, eglSurface)) { "Fluid surface lost" }
    }

    fun close() {
        if (display != EGL14.EGL_NO_DISPLAY) {
            if (eglContext != EGL14.EGL_NO_CONTEXT && eglSurface != EGL14.EGL_NO_SURFACE &&
                EGL14.eglMakeCurrent(display, eglSurface, eglSurface, eglContext)) {
                field?.close()
                pressure?.close()
                programs.forEach { it.close() }
                if (backgroundTexture != 0) glDeleteTextures(1, intArrayOf(backgroundTexture), 0)
                if (vao != 0) glDeleteVertexArrays(1, intArrayOf(vao), 0)
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
            if (eglContext != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglContext)
            EGL14.eglTerminate(display)
        }
        EGL14.eglReleaseThread()
        window.release()
    }
}
