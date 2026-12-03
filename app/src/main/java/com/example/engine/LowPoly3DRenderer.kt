package com.example.engine

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.data.GameCatalog
import com.example.model.FishMutation
import com.example.model.FishRarity
import com.example.model.FishSpecies
import com.example.model.FishingLocation
import com.example.model.FishingPhase
import com.example.model.RemotePlayerAvatar
import com.example.model.WeatherType
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

data class SceneRenderState(
    val location: FishingLocation = FishingLocation.SUWUK,
    val weather: WeatherType = WeatherType.CERAH,
    val fishingPhase: FishingPhase = FishingPhase.IDLE,
    val equippedRodId: String = "rod_bambu",
    val reelTension: Float = 0.5f,
    val remotePlayers: List<RemotePlayerAvatar> = emptyList(),
    val gachaActive: Boolean = false,
    val gachaRarity: FishRarity = FishRarity.COMMON,
    val gachaMutation: FishMutation = FishMutation.NORMAL,
    val showcaseSpecies: FishSpecies? = null
)

private data class Particle3D(
    var active: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var vz: Float = 0f,
    var life: Float = 0f,
    var maxLife: Float = 1f,
    var r: Float = 1f,
    var g: Float = 1f,
    var b: Float = 1f,
    var size: Float = 0.14f
)

class LowPoly3DRenderer : GLSurfaceView.Renderer {

    @Volatile
    var sceneState: SceneRenderState = SceneRenderState()

    // 360-degree Touch Orbit Camera State (degrees)
    @Volatile
    var camYawDeg: Float = 28f
    @Volatile
    var camPitchDeg: Float = 24f
    @Volatile
    var camDistance: Float = 11.5f

    private var smoothYaw = 28f
    private var smoothPitch = 24f
    private var smoothDist = 11.5f

    private var program = 0
    private var aPosition = 0
    private var aNormal = 0
    private var aColor = 0
    private var uMvpMatrix = 0
    private var uModelMatrix = 0
    private var uLightDir = 0
    private var uFogColor = 0
    private var uAmbient = 0
    private var uTime = 0
    private var uMutationMode = 0
    private var uIsWater = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var lastLocation: FishingLocation? = null
    private var envMesh: LowPolyMesh? = null
    private var avatarBodyMesh: LowPolyMesh? = null
    private var rodMesh: LowPolyMesh? = null
    private var bobberMesh: LowPolyMesh? = null
    private var particleMesh: LowPolyMesh? = null
    private var lineBuffer: FloatBuffer? = null
    private var starMesh: LowPolyMesh? = null

    // Water grid (18 x 18 quads)
    private val gridN = 18
    private val waterSize = 38f
    private val waterFloats = FloatArray(gridN * gridN * 6 * 9)
    private val waterHeightGrid = Array(gridN + 1) { FloatArray(gridN + 1) }
    private val waterBuffer: FloatBuffer = ByteBuffer.allocateDirect(waterFloats.size * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    // Gacha / Showcase fish mesh cache
    private var lastShowcaseId: String? = null
    private var showcaseMesh: LowPolyMesh? = null

    private val particles = Array(180) { Particle3D() }
    private var lastFrameNs = System.nanoTime()
    private var elapsedSec = 0f
    private var lightningFlash = 0f
    private var nextLightningSec = 4f
    private var prevPhase = FishingPhase.IDLE
    private var gachaAnimTimer = 0f
    private var wasGachaActive = false

    private val vertexShaderCode = """
        uniform mat4 uMvpMatrix;
        uniform mat4 uModelMatrix;
        attribute vec3 aPosition;
        attribute vec3 aNormal;
        attribute vec3 aColor;
        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying vec3 vColor;
        void main() {
            vec4 world = uModelMatrix * vec4(aPosition, 1.0);
            vWorldPos = world.xyz;
            vNormal = normalize(mat3(uModelMatrix) * aNormal);
            vColor = aColor;
            gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
        }
    """.trimIndent()

    private val fragmentShaderCode = """
        precision mediump float;
        uniform vec3 uLightDir;
        uniform vec3 uFogColor;
        uniform float uAmbient;
        uniform float uTime;
        uniform int uMutationMode;
        uniform int uIsWater;
        varying vec3 vWorldPos;
        varying vec3 vNormal;
        varying vec3 vColor;

        void main() {
            vec3 n = normalize(vNormal);
            float diff = max(dot(n, normalize(uLightDir)), 0.0);
            vec3 lit = vColor * (uAmbient * 0.55 + diff * 0.72);

            if (uIsWater == 1) {
                float fresnel = pow(1.0 - max(n.y, 0.0), 2.5);
                lit = mix(lit, uFogColor * 1.18, fresnel * 0.35);
            }

            // Mutation Shaders: 1=Albino, 2=Golden, 3=Electric, 4=Abyssal
            if (uMutationMode == 1) {
                float pearl = 0.5 + 0.5 * sin(vWorldPos.y * 6.0 + uTime * 2.5);
                lit = mix(lit, vec3(0.97, 0.98, 1.0), 0.68) + vec3(0.12, 0.14, 0.18) * pearl;
            } else if (uMutationMode == 2) {
                float glint = pow(max(sin(vWorldPos.x * 5.0 + vWorldPos.z * 5.0 + uTime * 4.0), 0.0), 4.0);
                vec3 gold = vec3(1.0, 0.78, 0.18);
                lit = mix(lit * 0.4, gold * (0.65 + diff * 0.65), 0.85) + vec3(1.0, 0.95, 0.7) * glint * 0.45;
            } else if (uMutationMode == 3) {
                float arc = pow(max(sin(vWorldPos.x * 11.0 - uTime * 9.0) * cos(vWorldPos.y * 9.0 + uTime * 6.0), 0.0), 3.0);
                lit = mix(lit, vec3(0.08, 0.72, 0.95), 0.45) + vec3(0.25, 0.95, 1.0) * arc * 0.9;
            } else if (uMutationMode == 4) {
                float pulse = 0.5 + 0.5 * sin(uTime * 3.2 + vWorldPos.x * 4.0);
                lit = lit * vec3(0.28, 0.22, 0.55) + vec3(0.45, 0.18, 0.85) * pulse * 0.38 + vec3(0.12, 0.85, 0.78) * (1.0 - max(n.y, 0.0)) * 0.32;
            }

            float dist = length(vWorldPos.xz);
            float fogFactor = clamp((dist - 14.0) / 22.0, 0.0, 1.0);
            vec3 finalColor = mix(lit, uFogColor, fogFactor);
            gl_FragColor = vec4(finalColor, 1.0);
        }
    """.trimIndent()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = createProgram(vertexShaderCode, fragmentShaderCode)
        aPosition = GLES20.glGetAttribLocation(program, "aPosition")
        aNormal = GLES20.glGetAttribLocation(program, "aNormal")
        aColor = GLES20.glGetAttribLocation(program, "aColor")
        uMvpMatrix = GLES20.glGetUniformLocation(program, "uMvpMatrix")
        uModelMatrix = GLES20.glGetUniformLocation(program, "uModelMatrix")
        uLightDir = GLES20.glGetUniformLocation(program, "uLightDir")
        uFogColor = GLES20.glGetUniformLocation(program, "uFogColor")
        uAmbient = GLES20.glGetUniformLocation(program, "uAmbient")
        uTime = GLES20.glGetUniformLocation(program, "uTime")
        uMutationMode = GLES20.glGetUniformLocation(program, "uMutationMode")
        uIsWater = GLES20.glGetUniformLocation(program, "uIsWater")

        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glEnable(GLES20.GL_CULL_FACE)
        GLES20.glCullFace(GLES20.GL_BACK)

        buildStaticPrimitives()
        buildStarfield()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val ratio = width.toFloat() / max(height, 1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 48f, ratio, 0.4f, 95f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.06f)
        lastFrameNs = now
        elapsedSec += dt

        val state = sceneState
        if (lastLocation != state.location) {
            envMesh = buildLocationMesh(state.location)
            lastLocation = state.location
        }

        // Gacha camera transition & rarity particles
        if (state.gachaActive && !wasGachaActive) {
            gachaAnimTimer = 0f
            spawnRarityBurst(state.gachaRarity)
        }
        wasGachaActive = state.gachaActive
        if (state.gachaActive) {
            gachaAnimTimer += dt
        }

        // Splash particles on phase change
        if (state.fishingPhase != prevPhase) {
            if (state.fishingPhase == FishingPhase.WAITING || state.fishingPhase == FishingPhase.BITING) {
                spawnSplash(0f, 0.1f, -4.6f, 22, 0.65f, 0.90f, 1.0f)
            } else if (state.fishingPhase == FishingPhase.CAUGHT) {
                spawnSplash(0f, 0.25f, -3.5f, 34, 0.98f, 0.85f, 0.35f)
            }
            prevPhase = state.fishingPhase
        }

        // Storm lightning
        if (state.weather == WeatherType.BADAI) {
            if (elapsedSec > nextLightningSec) {
                lightningFlash = 1.0f
                nextLightningSec = elapsedSec + 3.5f + Random.nextFloat() * 5.0f
            }
            lightningFlash = (lightningFlash - dt * 2.8f).coerceAtLeast(0f)
        } else {
            lightningFlash = 0f
        }

        // Weather rain particles
        if (state.weather == WeatherType.HUJAN || state.weather == WeatherType.BADAI) {
            val dropsPerFrame = if (state.weather == WeatherType.BADAI) 5 else 2
            repeat(dropsPerFrame) {
                spawnRainDrop()
            }
        }
        updateParticles(dt)

        // Smooth camera interpolation (plus automated 3D orbit sweep during Gacha!)
        val targetYaw = if (state.gachaActive) camYawDeg + gachaAnimTimer * 52f else camYawDeg
        val targetPitch = if (state.gachaActive) 18f else camPitchDeg
        val targetDist = if (state.gachaActive) 6.2f else camDistance
        smoothYaw += (targetYaw - smoothYaw) * min(1f, dt * 10f)
        smoothPitch += (targetPitch - smoothPitch) * min(1f, dt * 10f)
        smoothDist += (targetDist - smoothDist) * min(1f, dt * 10f)

        val yawRad = Math.toRadians(smoothYaw.toDouble()).toFloat()
        val pitchRad = Math.toRadians(smoothPitch.toDouble()).toFloat()
        val focusY = if (state.gachaActive) 1.85f else 1.15f
        val focusZ = if (state.gachaActive) -1.2f else -1.8f
        val eyeX = sin(yawRad) * cos(pitchRad) * smoothDist
        val eyeY = focusY + sin(pitchRad) * smoothDist
        val eyeZ = focusZ + cos(yawRad) * cos(pitchRad) * smoothDist

        Matrix.setLookAtM(viewMatrix, 0, eyeX, eyeY, eyeZ, 0f, focusY, focusZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        // Sky / Fog Color
        val (sr, sg, sb) = state.weather.skyHorizonColor.toRgbTriple()
        val flashAdd = lightningFlash * 0.45f
        val fogR = (sr + flashAdd).coerceAtMost(1f)
        val fogG = (sg + flashAdd).coerceAtMost(1f)
        val fogB = (sb + flashAdd).coerceAtMost(1f)
        GLES20.glClearColor(fogR, fogG, fogB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        GLES20.glUseProgram(program)
        GLES20.glUniform3f(uFogColor, fogR, fogG, fogB)
        GLES20.glUniform1f(uAmbient, state.weather.ambientFactor + lightningFlash * 0.6f)
        GLES20.glUniform1f(uTime, elapsedSec)
        val lx = if (state.weather == WeatherType.MALAM_BERBINTANG) -0.4f else 0.55f
        val ly = if (state.weather == WeatherType.MALAM_BERBINTANG) 0.72f else 0.85f
        GLES20.glUniform3f(uLightDir, lx, ly, 0.45f)

        // 1. Starfield if Malam Berbintang
        if (state.weather == WeatherType.MALAM_BERBINTANG) {
            starMesh?.let { drawMesh(it, 0f, 0f, 0f, 0f, 1f, mutationMode = 0, isWater = false) }
        }

        // 2. Animated Low-Poly Water Grid
        updateWaterMesh(state.location, elapsedSec)
        Matrix.setIdentityM(modelMatrix, 0)
        drawBufferMesh(waterBuffer, gridN * gridN * 6, modelMatrix, mutationMode = 0, isWater = true)

        // 3. Location Low-Poly Environment
        envMesh?.let { drawMesh(it, 0f, 0f, 0f, 0f, 1f, mutationMode = 0, isWater = false) }

        // 4. Local Player Avatar + Rod + Bobber + Fishing Line
        drawAngler(
            x = 0f,
            y = 0.58f,
            z = 1.65f,
            yawDeg = 180f,
            rodId = state.equippedRodId,
            phase = state.fishingPhase,
            tension = state.reelTension,
            isLocal = true
        )

        // 5. Remote Multiplayer Avatars (up to 4 others in same location)
        val sameMapPeers = state.remotePlayers.filter { it.locationId == state.location.id }.take(4)
        sameMapPeers.forEachIndexed { idx, peer ->
            val slotOffsetX = when (idx) {
                0 -> -2.2f
                1 -> 2.2f
                2 -> -3.8f
                else -> 3.8f
            }
            val peerX = if (peer.posX == 0f) slotOffsetX else peer.posX.coerceIn(-4.5f, 4.5f)
            val peerZ = if (peer.posZ == 0f) 1.75f else peer.posZ.coerceIn(0.6f, 2.8f)
            val peerPhase = FishingPhase.entries.firstOrNull { it.id == peer.fishingState } ?: FishingPhase.IDLE
            drawAngler(
                x = peerX,
                y = 0.58f,
                z = peerZ,
                yawDeg = 180f,
                rodId = peer.rodId,
                phase = peerPhase,
                tension = 0.5f,
                isLocal = false
            )
        }

        // 6. 3D Gacha / Showcase Fish
        if (state.gachaActive) {
            drawGachaOrbAndShowcase(state)
        } else if (state.showcaseSpecies != null && state.fishingPhase == FishingPhase.CAUGHT) {
            drawCaughtFishShowcase(state.showcaseSpecies, state.gachaMutation)
        }

        // 7. 3D Particles (Splash, Rain, Gacha Rarity)
        drawParticles()
    }

    private fun drawAngler(
        x: Float, y: Float, z: Float,
        yawDeg: Float,
        rodId: String,
        phase: FishingPhase,
        tension: Float,
        isLocal: Boolean
    ) {
        val body = avatarBodyMesh ?: return
        val rod = rodMesh ?: return
        val bobber = bobberMesh ?: return
        val rodData = GameCatalog.findRod(rodId)
        val (rr, rg, rb) = rodData.primaryColorHex.toRgbTriple()

        // Body bob
        val breath = sin(elapsedSec * 2.4f + x) * 0.03f
        drawMesh(body, x, y + breath, z, yawDeg, if (isLocal) 1f else 0.94f, 0, false)

        // Rod pivot near right hand
        val rodPitch = when (phase) {
            FishingPhase.IDLE -> 32f
            FishingPhase.CASTING -> -12f + sin(elapsedSec * 14f) * 28f
            FishingPhase.WAITING -> 22f + sin(elapsedSec * 2.2f) * 2f
            FishingPhase.BITING -> 12f + sin(elapsedSec * 22f) * 9f
            FishingPhase.REELING -> 48f + tension * 18f + sin(elapsedSec * 18f) * 4f
            FishingPhase.CAUGHT -> 62f
        }
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x + 0.32f, y + 0.88f, z - 0.15f)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, rodPitch, 1f, 0f, 0f)
        drawBufferMesh(rod.buffer, rod.vertexCount, modelMatrix, 0, false)

        // Rod tip approximate world position
        val pitchRad = Math.toRadians(rodPitch.toDouble()).toFloat()
        val rodLen = 2.15f
        val tipX = x + 0.32f
        val tipY = y + 0.88f + sin(pitchRad) * rodLen
        val tipZ = z - 0.15f - cos(pitchRad) * rodLen

        if (phase == FishingPhase.WAITING || phase == FishingPhase.BITING || phase == FishingPhase.REELING) {
            val bobZ = if (phase == FishingPhase.REELING) -3.4f - (1f - tension) * 1.4f else -4.6f
            val bobY = if (phase == FishingPhase.BITING) {
                -0.12f + sin(elapsedSec * 26f) * 0.14f
            } else {
                sin(elapsedSec * 2.5f + bobZ) * 0.08f
            }
            val bobX = x + if (phase == FishingPhase.REELING) sin(elapsedSec * 9f) * 0.35f else 0f

            drawMesh(bobber, bobX, bobY + 0.08f, bobZ, elapsedSec * 40f, 1f, 0, false)
            drawFishingLine(tipX, tipY, tipZ, bobX, bobY + 0.12f, bobZ, rr, rg, rb)
        }
    }

    private fun drawFishingLine(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        r: Float, g: Float, b: Float
    ) {
        val segs = 8
        val floats = FloatArray((segs + 1) * 9)
        for (i in 0..segs) {
            val t = i.toFloat() / segs
            val sag = sin(t * PI).toFloat() * -0.25f
            val px = x0 + (x1 - x0) * t
            val py = y0 + (y1 - y0) * t + sag
            val pz = z0 + (z1 - z0) * t
            val idx = i * 9
            floats[idx] = px; floats[idx + 1] = py; floats[idx + 2] = pz
            floats[idx + 3] = 0f; floats[idx + 4] = 1f; floats[idx + 5] = 0f
            floats[idx + 6] = 0.88f; floats[idx + 7] = 0.94f; floats[idx + 8] = 1.0f
        }
        val buf = lineBuffer ?: ByteBuffer.allocateDirect((segs + 1) * 9 * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().also { lineBuffer = it }
        buf.clear()
        buf.put(floats)
        buf.position(0)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniform1i(uMutationMode, 0)
        GLES20.glUniform1i(uIsWater, 0)

        bindAttributes(buf)
        GLES20.glLineWidth(3.0f)
        GLES20.glDrawArrays(GLES20.GL_LINE_STRIP, 0, segs + 1)
    }

    private fun drawGachaOrbAndShowcase(state: SceneRenderState) {
        val mb = MeshBuilder(64)
        val (r, g, b) = state.gachaRarity.colorHex.toRgbTriple()
        mb.addPrismRock(0f, 0f, 0f, 0.85f, 0.95f, 0.85f, r, g, b)
        val orb = mb.build()
        val spin = elapsedSec * 160f
        val hoverY = 1.95f + sin(elapsedSec * 4.5f) * 0.22f
        val mutMode = if (state.gachaRarity.ordinal >= FishRarity.LEGENDARY.ordinal) 2 else 3
        drawMesh(orb, 0f, hoverY, -1.2f, spin, 1.15f, mutMode, false)
    }

    private fun drawCaughtFishShowcase(species: FishSpecies, mutation: FishMutation) {
        if (lastShowcaseId != species.id || showcaseMesh == null) {
            val mb = MeshBuilder(64)
            val (pr, pg, pb) = species.primaryColorHex.toRgbTriple()
            val (sr, sg, sb) = species.secondaryColorHex.toRgbTriple()
            mb.addLowPolyFish(species.bodyLength, species.bodyHeight, species.bodyWidth, pr, pg, pb, sr, sg, sb)
            showcaseMesh = mb.build()
            lastShowcaseId = species.id
        }
        showcaseMesh?.let { mesh ->
            val bobY = 2.0f + sin(elapsedSec * 3.8f) * 0.16f
            drawMesh(mesh, 0f, bobY, -0.6f, elapsedSec * 75f, 1.15f, mutation.shaderMode, false)
        }
    }

    private fun drawMesh(
        mesh: LowPolyMesh,
        tx: Float, ty: Float, tz: Float,
        rotY: Float, scale: Float,
        mutationMode: Int,
        isWater: Boolean
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, tx, ty, tz)
        if (rotY != 0f) Matrix.rotateM(modelMatrix, 0, rotY, 0f, 1f, 0f)
        if (scale != 1f) Matrix.scaleM(modelMatrix, 0, scale, scale, scale)
        drawBufferMesh(mesh.buffer, mesh.vertexCount, modelMatrix, mutationMode, isWater)
    }

    private fun drawBufferMesh(
        buffer: FloatBuffer,
        vertexCount: Int,
        model: FloatArray,
        mutationMode: Int,
        isWater: Boolean
    ) {
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, model, 0)
        GLES20.glUniformMatrix4fv(uModelMatrix, 1, false, model, 0)
        GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniform1i(uMutationMode, mutationMode)
        GLES20.glUniform1i(uIsWater, if (isWater) 1 else 0)
        bindAttributes(buffer)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
    }

    private fun bindAttributes(buffer: FloatBuffer) {
        val stride = 9 * 4
        buffer.position(0)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aPosition, 3, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(3)
        GLES20.glEnableVertexAttribArray(aNormal)
        GLES20.glVertexAttribPointer(aNormal, 3, GLES20.GL_FLOAT, false, stride, buffer)

        buffer.position(6)
        GLES20.glEnableVertexAttribArray(aColor)
        GLES20.glVertexAttribPointer(aColor, 3, GLES20.GL_FLOAT, false, stride, buffer)
    }

    private fun buildStaticPrimitives() {
        // Stylized Low-Poly Angler
        val ab = MeshBuilder(64)
        // Boots / legs
        ab.addBox(-0.14f, 0.25f, 0f, 0.18f, 0.5f, 0.2f, 0.16f, 0.20f, 0.28f)
        ab.addBox(0.14f, 0.25f, 0f, 0.18f, 0.5f, 0.2f, 0.16f, 0.20f, 0.28f)
        // Torso jacket
        ab.addBox(0f, 0.78f, 0f, 0.52f, 0.58f, 0.30f, 0.11f, 0.48f, 0.72f)
        // Vest highlight
        ab.addBox(0f, 0.80f, 0.04f, 0.44f, 0.42f, 0.32f, 0.92f, 0.62f, 0.18f)
        // Head
        ab.addBox(0f, 1.24f, 0f, 0.32f, 0.32f, 0.30f, 0.94f, 0.78f, 0.64f)
        // Straw/Angler Hat
        ab.addCone(0f, 1.38f, 0f, 0.36f, 0.22f, 7, 0.85f, 0.72f, 0.42f)
        avatarBodyMesh = ab.build()

        // Fishing Rod pointing forward (-Z)
        val rb = MeshBuilder(32)
        rb.addBox(0f, 0f, -0.25f, 0.06f, 0.06f, 0.55f, 0.35f, 0.22f, 0.12f)
        rb.addBox(0f, 0.02f, -1.25f, 0.035f, 0.035f, 1.65f, 0.85f, 0.88f, 0.92f)
        rodMesh = rb.build()

        // Bobber
        val bb = MeshBuilder(24)
        bb.addCone(0f, 0f, 0f, 0.12f, 0.20f, 6, 0.95f, 0.22f, 0.20f)
        bb.addCone(0f, 0f, 0f, 0.12f, -0.14f, 6, 0.96f, 0.96f, 0.96f)
        bobberMesh = bb.build()

        // Particle cube
        val pb = MeshBuilder(16)
        pb.addBox(0f, 0f, 0f, 1f, 1f, 1f, 1f, 1f, 1f)
        particleMesh = pb.build()
    }

    private fun buildStarfield() {
        val sb = MeshBuilder(180)
        val rnd = Random(42)
        repeat(75) {
            val theta = rnd.nextFloat() * 2f * PI.toFloat()
            val phi = 0.2f + rnd.nextFloat() * 1.1f
            val dist = 30f
            val x = cos(theta) * cos(phi) * dist
            val y = sin(phi) * dist + 2f
            val z = sin(theta) * cos(phi) * dist
            sb.addBox(x, y, z, 0.22f, 0.22f, 0.22f, 0.95f, 0.97f, 1.0f)
        }
        starMesh = sb.build()
    }

    private fun buildLocationMesh(location: FishingLocation): LowPolyMesh {
        val mb = MeshBuilder(400)
        val (tr, tg, tb) = location.terrainColor.toRgbTriple()

        // Shared wooden fishing pier/dock extending to z = 1.2
        mb.addBox(0f, 0.42f, 2.2f, 9.6f, 0.30f, 3.8f, 0.48f, 0.32f, 0.18f)
        // Pier support posts
        for (px in listOf(-4.2f, -1.6f, 1.6f, 4.2f)) {
            mb.addBox(px, 0.1f, 0.55f, 0.22f, 0.95f, 0.22f, 0.34f, 0.22f, 0.12f)
            mb.addBox(px, 0.1f, 3.6f, 0.22f, 0.95f, 0.22f, 0.34f, 0.22f, 0.12f)
        }

        when (location) {
            FishingLocation.SUWUK -> {
                // Sandy shore behind pier
                mb.addBox(0f, 0.15f, 7.5f, 36f, 0.8f, 9.5f, tr, tg, tb)
                // Volcanic basalt karang sea stacks
                mb.addPrismRock(-8.5f, 0.8f, -9.5f, 2.6f, 3.8f, 2.2f, 0.26f, 0.27f, 0.31f)
                mb.addPrismRock(9.2f, 1.0f, -11.0f, 3.2f, 4.6f, 2.8f, 0.24f, 0.25f, 0.29f)
                mb.addPrismRock(-13.5f, 0.6f, -3.5f, 2.1f, 2.5f, 1.9f, 0.30f, 0.31f, 0.35f)
                // Coastal palms
                addLowPolyTree(mb, -6.5f, 0.55f, 4.8f, 1.3f, 0.42f, 0.28f, 0.16f, 0.14f, 0.62f, 0.26f)
                addLowPolyTree(mb, 6.8f, 0.55f, 5.2f, 1.15f, 0.42f, 0.28f, 0.16f, 0.16f, 0.66f, 0.28f)
            }
            FishingLocation.SEMPOR -> {
                // Rolling green highland hills around reservoir
                mb.addBox(0f, 0.15f, 7.2f, 36f, 0.8f, 9.0f, tr, tg, tb)
                mb.addPrismRock(-11f, 1.4f, -13f, 6.5f, 4.5f, 4.0f, 0.22f, 0.52f, 0.26f)
                mb.addPrismRock(0f, 1.8f, -15f, 8.5f, 5.5f, 4.5f, 0.26f, 0.56f, 0.28f)
                mb.addPrismRock(11.5f, 1.5f, -12.5f, 6.2f, 4.2f, 4.2f, 0.20f, 0.48f, 0.24f)
                addLowPolyTree(mb, -7.2f, 0.55f, 4.4f, 1.1f, 0.38f, 0.24f, 0.14f, 0.18f, 0.54f, 0.22f)
                addLowPolyTree(mb, 7.6f, 0.55f, 4.7f, 1.25f, 0.38f, 0.24f, 0.14f, 0.15f, 0.58f, 0.24f)
            }
            FishingLocation.WADASLINTANG -> {
                // Dam concrete embankment & rocky cliffs
                mb.addBox(0f, 0.2f, 7.4f, 36f, 0.9f, 9.0f, tr, tg, tb)
                mb.addBox(0f, 2.2f, -14.5f, 28f, 4.6f, 2.2f, 0.46f, 0.50f, 0.54f)
                for (bx in -10..10 step 5) {
                    mb.addBox(bx.toFloat(), 2.3f, -13.2f, 0.9f, 4.8f, 1.1f, 0.36f, 0.40f, 0.45f)
                }
                mb.addPrismRock(-13f, 1.8f, -7f, 3.8f, 5.2f, 4.5f, 0.38f, 0.40f, 0.44f)
                mb.addPrismRock(13f, 1.9f, -6.5f, 4.0f, 5.4f, 4.2f, 0.35f, 0.38f, 0.42f)
            }
            FishingLocation.SUNGAI -> {
                // Twin lush riverbanks + boulders + trees
                mb.addBox(0f, 0.15f, 7.2f, 36f, 0.8f, 9.0f, tr, tg, tb)
                mb.addBox(0f, 0.25f, -11.5f, 36f, 1.0f, 7.5f, 0.26f, 0.58f, 0.27f)
                mb.addPrismRock(-6.5f, 0.45f, -7.2f, 1.4f, 0.9f, 1.2f, 0.48f, 0.49f, 0.50f)
                mb.addPrismRock(7.4f, 0.45f, -6.8f, 1.6f, 1.0f, 1.3f, 0.46f, 0.47f, 0.49f)
                addLowPolyTree(mb, -8f, 0.7f, -9.5f, 1.2f, 0.38f, 0.25f, 0.14f, 0.16f, 0.58f, 0.22f)
                addLowPolyTree(mb, 2.5f, 0.7f, -9.8f, 1.35f, 0.38f, 0.25f, 0.14f, 0.18f, 0.62f, 0.24f)
                addLowPolyTree(mb, 9.5f, 0.7f, -9.2f, 1.1f, 0.38f, 0.25f, 0.14f, 0.14f, 0.55f, 0.20f)
                addLowPolyTree(mb, -6.2f, 0.55f, 4.6f, 1.15f, 0.38f, 0.25f, 0.14f, 0.16f, 0.60f, 0.24f)
            }
        }
        return mb.build()
    }

    private fun addLowPolyTree(
        mb: MeshBuilder,
        x: Float, y: Float, z: Float,
        scale: Float,
        tr: Float, tg: Float, tb: Float,
        lr: Float, lg: Float, lb: Float
    ) {
        mb.addBox(x, y + 0.9f * scale, z, 0.28f * scale, 1.8f * scale, 0.28f * scale, tr, tg, tb)
        mb.addCone(x, y + 1.55f * scale, z, 1.05f * scale, 1.45f * scale, 6, lr, lg, lb)
        mb.addCone(x, y + 2.35f * scale, z, 0.78f * scale, 1.25f * scale, 6, lr * 1.1f, lg * 1.1f, lb * 1.1f)
    }

    private fun updateWaterMesh(location: FishingLocation, time: Float) {
        val (dr, dg, db) = location.waterDeepColor.toRgbTriple()
        val (sr, sg, sb) = location.waterShallowColor.toRgbTriple()
        val step = waterSize / gridN
        val half = waterSize * 0.5f
        val amp = location.waveAmplitude
        val spd = location.waveSpeed

        for (iz in 0..gridN) {
            val z = -half + iz * step - 4f
            for (ix in 0..gridN) {
                val x = -half + ix * step
                val wave1 = sin(x * 0.45f + time * spd) * amp
                val wave2 = cos(z * 0.52f - time * spd * 0.85f) * (amp * 0.7f)
                waterHeightGrid[iz][ix] = wave1 + wave2
            }
        }

        var idx = 0
        for (iz in 0 until gridN) {
            val z0 = -half + iz * step - 4f
            val z1 = z0 + step
            for (ix in 0 until gridN) {
                val x0 = -half + ix * step
                val x1 = x0 + step
                val y00 = waterHeightGrid[iz][ix]
                val y10 = waterHeightGrid[iz][ix + 1]
                val y01 = waterHeightGrid[iz + 1][ix]
                val y11 = waterHeightGrid[iz + 1][ix + 1]

                val depthBlend = ((iz.toFloat() / gridN)).coerceIn(0f, 1f)
                val baseR = dr + (sr - dr) * depthBlend
                val baseG = dg + (sg - dg) * depthBlend
                val baseB = db + (sb - db) * depthBlend

                val foam = if ((y00 + y11) * 0.5f > amp * 0.95f) 0.14f else 0f
                val r = (baseR + foam).coerceAtMost(1f)
                val g = (baseG + foam).coerceAtMost(1f)
                val b = (baseB + foam).coerceAtMost(1f)

                idx = writeWaterTri(idx, x0, y00, z0, x0, y01, z1, x1, y11, z1, r, g, b)
                idx = writeWaterTri(idx, x0, y00, z0, x1, y11, z1, x1, y10, z0, r * 0.94f, g * 0.94f, b * 0.94f)
            }
        }
        waterBuffer.clear()
        waterBuffer.put(waterFloats)
        waterBuffer.position(0)
    }

    private fun writeWaterTri(
        startIdx: Int,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        r: Float, g: Float, b: Float
    ): Int {
        val ux = x2 - x1; val uy = y2 - y1; val uz = z2 - z1
        val vx = x3 - x1; val vy = y3 - y1; val vz = z3 - z1
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len
        var i = startIdx
        val f = waterFloats
        f[i++] = x1; f[i++] = y1; f[i++] = z1; f[i++] = nx; f[i++] = ny; f[i++] = nz; f[i++] = r; f[i++] = g; f[i++] = b
        f[i++] = x2; f[i++] = y2; f[i++] = z2; f[i++] = nx; f[i++] = ny; f[i++] = nz; f[i++] = r; f[i++] = g; f[i++] = b
        f[i++] = x3; f[i++] = y3; f[i++] = z3; f[i++] = nx; f[i++] = ny; f[i++] = nz; f[i++] = r; f[i++] = g; f[i++] = b
        return i
    }

    private fun spawnSplash(cx: Float, cy: Float, cz: Float, count: Int, r: Float, g: Float, b: Float) {
        var spawned = 0
        for (p in particles) {
            if (!p.active) {
                p.active = true
                p.x = cx + (Random.nextFloat() - 0.5f) * 0.5f
                p.y = cy
                p.z = cz + (Random.nextFloat() - 0.5f) * 0.5f
                p.vx = (Random.nextFloat() - 0.5f) * 3.2f
                p.vy = 1.8f + Random.nextFloat() * 2.5f
                p.vz = (Random.nextFloat() - 0.5f) * 3.2f
                p.life = 0f
                p.maxLife = 0.65f + Random.nextFloat() * 0.35f
                p.r = r; p.g = g; p.b = b
                p.size = 0.14f
                spawned++
                if (spawned >= count) break
            }
        }
    }

    private fun spawnRarityBurst(rarity: FishRarity) {
        val (r, g, b) = rarity.colorHex.toRgbTriple()
        spawnSplash(0f, 1.9f, -1.2f, 42, r, g, b)
    }

    private fun spawnRainDrop() {
        for (p in particles) {
            if (!p.active) {
                p.active = true
                p.x = (Random.nextFloat() - 0.5f) * 18f
                p.y = 7.5f + Random.nextFloat() * 3f
                p.z = (Random.nextFloat() - 0.5f) * 18f - 2f
                p.vx = -0.8f
                p.vy = -12.5f
                p.vz = 0.4f
                p.life = 0f
                p.maxLife = 0.72f
                p.r = 0.70f; p.g = 0.85f; p.b = 0.98f
                p.size = 0.08f
                break
            }
        }
    }

    private fun updateParticles(dt: Float) {
        for (p in particles) {
            if (!p.active) continue
            p.life += dt
            if (p.life >= p.maxLife || p.y < -0.5f) {
                p.active = false
                continue
            }
            p.x += p.vx * dt
            p.y += p.vy * dt
            p.z += p.vz * dt
            if (p.vy > -9f) {
                p.vy -= 6.5f * dt
            }
        }
    }

    private fun drawParticles() {
        val mesh = particleMesh ?: return
        for (p in particles) {
            if (!p.active) continue
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, p.x, p.y, p.z)
            Matrix.scaleM(modelMatrix, 0, p.size, p.size * 1.4f, p.size)
            // Tint via fog mix or uniform? Draw using particle buffer directly:
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uModelMatrix, 1, false, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(uMvpMatrix, 1, false, mvpMatrix, 0)
            GLES20.glUniform1i(uMutationMode, 0)
            GLES20.glUniform1i(uIsWater, 0)
            bindAttributes(mesh.buffer)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, mesh.vertexCount)
        }
    }

    private fun createProgram(vertexSource: String, fragmentSource: String): Int {
        val vs = loadShader(GLES20.GL_VERTEX_SHADER, vertexSource)
        val fs = loadShader(GLES20.GL_FRAGMENT_SHADER, fragmentSource)
        return GLES20.glCreateProgram().also { prog ->
            GLES20.glAttachShader(prog, vs)
            GLES20.glAttachShader(prog, fs)
            GLES20.glLinkProgram(prog)
        }
    }

    private fun loadShader(type: Int, shaderCode: String): Int {
        return GLES20.glCreateShader(type).also { shader ->
            GLES20.glShaderSource(shader, shaderCode)
            GLES20.glCompileShader(shader)
        }
    }
}
