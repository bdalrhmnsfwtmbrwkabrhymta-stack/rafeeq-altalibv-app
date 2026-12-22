package com.app.games

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

enum class RunPhase {
    OBSTACLE_SPRINT,
    QUESTION_WARNING,
    QUESTION_APPROACH,
    BOSS_CELEBRATION
}

enum class ObstacleType {
    TIRE_STACK,     // Low-medium rubber tire stack -> Jump over OR change lane
    LOW_BARRICADE,  // Striped Subway road barrier -> Jump over OR change lane
    OVERHEAD_BEAM,  // High gantry/laser barrier -> Slide/Roll under OR change lane
    TALL_BLOCKER    // Tall 3D Subway Metro train car -> Must switch lane left/right
}

data class TrackObstacleEntity(
    val id: Long,
    val waveId: Int,
    var lane: Int, // 0 = Left, 1 = Center, 2 = Right
    val type: ObstacleType,
    var z: Float,  // 0.0 (horizon) -> 1.0 (player)
    var resolved: Boolean = false,
    var wasDodgedCleanly: Boolean = false,
    var nearMissAwarded: Boolean = false
)

data class TrackCoinEntity(
    val id: Long,
    var lane: Int,
    var z: Float,
    val elevationOffset: Float = 0f, // > 0f for jumping coin arcs over tires/hurdles
    var collected: Boolean = false
)

data class CelebrationParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val color: Color,
    val size: Float,
    val isCoin: Boolean,
    var life: Float = 1f
)

data class FloatingScorePopup(
    val id: Long,
    val text: String,
    val color: Color,
    var x: Float,
    var y: Float,
    var life: Float = 1f
)

enum class ObstacleHitOutcome {
    NO_CONTACT,
    CLEARED_BY_JUMP,
    CLEARED_BY_SLIDE,
    HIT_OBSTACLE
}

/**
 * Pure, deterministic collision and answer-evaluation engine (100% unit-testable).
 */
object RunnerCollisionEvaluator {

    /**
     * Evaluates collision between the runner and an approaching obstacle when obstacle.z enters the player zone.
     * - TIRE_STACK / LOW_BARRICADE: cleared if jumping (jumpArcNormalized >= 0.22f)
     * - OVERHEAD_BEAM: cleared if sliding (isSliding == true)
     * - TALL_BLOCKER: always hits if in the same lane (must change lane)
     */
    fun evaluateObstacle(
        playerLane: Int,
        obstacleLane: Int,
        obstacleType: ObstacleType,
        jumpArcNormalized: Float,
        isSliding: Boolean
    ): ObstacleHitOutcome {
        if (playerLane != obstacleLane) return ObstacleHitOutcome.NO_CONTACT
        return when (obstacleType) {
            ObstacleType.TIRE_STACK, ObstacleType.LOW_BARRICADE -> {
                if (jumpArcNormalized >= 0.22f) ObstacleHitOutcome.CLEARED_BY_JUMP
                else ObstacleHitOutcome.HIT_OBSTACLE
            }
            ObstacleType.OVERHEAD_BEAM -> {
                if (isSliding) ObstacleHitOutcome.CLEARED_BY_SLIDE
                else ObstacleHitOutcome.HIT_OBSTACLE
            }
            ObstacleType.TALL_BLOCKER -> ObstacleHitOutcome.HIT_OBSTACLE
        }
    }

    /**
     * Evaluates collision using continuous horizontal lane coordinate `playerLaneX` (0f..2f)
     * for ultra-responsive, fair Subway Surfers hitbox feel!
     */
    fun evaluateObstacleContinuous(
        playerLaneX: Float,
        obstacleLane: Int,
        obstacleType: ObstacleType,
        jumpHeightNorm: Float,
        isSliding: Boolean
    ): ObstacleHitOutcome {
        // Forgiving 0.42-lane overlap radius so mid-switch dodges feel crisp & fair
        if (abs(playerLaneX - obstacleLane.toFloat()) > 0.42f) {
            return ObstacleHitOutcome.NO_CONTACT
        }
        return when (obstacleType) {
            ObstacleType.TIRE_STACK, ObstacleType.LOW_BARRICADE -> {
                if (jumpHeightNorm >= 0.20f) ObstacleHitOutcome.CLEARED_BY_JUMP
                else ObstacleHitOutcome.HIT_OBSTACLE
            }
            ObstacleType.OVERHEAD_BEAM -> {
                if (isSliding) ObstacleHitOutcome.CLEARED_BY_SLIDE
                else ObstacleHitOutcome.HIT_OBSTACLE
            }
            ObstacleType.TALL_BLOCKER -> ObstacleHitOutcome.HIT_OBSTACLE
        }
    }

    /**
     * Evaluates whether the player's physical lane (0 = Left, 1 = Center, 2 = Right) matches the
     * locked Question Gate's exact correctIndex.
     */
    fun isAnswerGateCorrect(playerLane: Int, lockedQuestion: GameQuestion): Boolean {
        val safeCorrect = lockedQuestion.correctIndex.coerceIn(0, (lockedQuestion.options.size - 1).coerceAtLeast(0))
        return playerLane == safeCorrect
    }
}

/**
 * Generates fair, thrilling Subway Surfers-style obstacle waves + guiding coin arcs.
 * Mathematically guarantees EVERY wave has at least one cleanly passable lane or jump/slide solution.
 */
object ObstacleWaveGenerator {

    data class GeneratedWave(
        val obstacles: List<TrackObstacleEntity>,
        val coins: List<TrackCoinEntity>
    )

    fun generateWave(
        waveId: Int,
        stageNumber: Int,
        nextObstacleIdStart: Long,
        nextCoinIdStart: Long,
        random: Random = Random.Default
    ): GeneratedWave {
        var obsId = nextObstacleIdStart
        var coinId = nextCoinIdStart
        val obstacles = mutableListOf<TrackObstacleEntity>()
        val coins = mutableListOf<TrackCoinEntity>()

        val safeLane = random.nextInt(0, 3)
        val otherLanes = listOf(0, 1, 2).filter { it != safeLane }.shuffled(random)
        val patternRoll = (waveId + stageNumber + random.nextInt(4)) % 4

        when (patternRoll) {
            0 -> {
                val jumpLane = otherLanes[0]
                val tallLane = otherLanes[1]
                obstacles += TrackObstacleEntity(
                    id = obsId++,
                    waveId = waveId,
                    lane = jumpLane,
                    type = ObstacleType.TIRE_STACK,
                    z = 0.03f
                )
                if (stageNumber >= 2 || waveId >= 2) {
                    obstacles += TrackObstacleEntity(
                        id = obsId++,
                        waveId = waveId,
                        lane = tallLane,
                        type = ObstacleType.TALL_BLOCKER,
                        z = 0.03f
                    )
                }
                for (c in 0..4) {
                    val arcZ = (0.01f + c * 0.042f).coerceAtLeast(0.01f)
                    val elev = sin((c / 4f) * PI.toFloat()) * 84f
                    coins += TrackCoinEntity(
                        id = coinId++,
                        lane = jumpLane,
                        z = arcZ,
                        elevationOffset = elev
                    )
                }
            }
            1 -> {
                obstacles += TrackObstacleEntity(
                    id = obsId++,
                    waveId = waveId,
                    lane = otherLanes[0],
                    type = ObstacleType.LOW_BARRICADE,
                    z = 0.03f
                )
                obstacles += TrackObstacleEntity(
                    id = obsId++,
                    waveId = waveId,
                    lane = otherLanes[1],
                    type = ObstacleType.TIRE_STACK,
                    z = 0.03f
                )
                for (c in 0..4) {
                    coins += TrackCoinEntity(
                        id = coinId++,
                        lane = safeLane,
                        z = 0.02f + c * 0.048f,
                        elevationOffset = 0f
                    )
                }
            }
            2 -> {
                val slideLane = otherLanes[0]
                obstacles += TrackObstacleEntity(
                    id = obsId++,
                    waveId = waveId,
                    lane = slideLane,
                    type = ObstacleType.OVERHEAD_BEAM,
                    z = 0.03f
                )
                obstacles += TrackObstacleEntity(
                    id = obsId++,
                    waveId = waveId,
                    lane = otherLanes[1],
                    type = ObstacleType.TALL_BLOCKER,
                    z = 0.03f
                )
                for (c in 0..3) {
                    coins += TrackCoinEntity(
                        id = coinId++,
                        lane = slideLane,
                        z = 0.02f + c * 0.050f,
                        elevationOffset = 0f
                    )
                }
            }
            else -> {
                obstacles += TrackObstacleEntity(
                    id = obsId++,
                    waveId = waveId,
                    lane = otherLanes[0],
                    type = ObstacleType.TALL_BLOCKER,
                    z = 0.03f
                )
                obstacles += TrackObstacleEntity(
                    id = obsId++,
                    waveId = waveId,
                    lane = otherLanes[1],
                    type = ObstacleType.LOW_BARRICADE,
                    z = 0.03f
                )
                for (c in 0..4) {
                    coins += TrackCoinEntity(
                        id = coinId++,
                        lane = safeLane,
                        z = 0.02f + c * 0.048f,
                        elevationOffset = 0f
                    )
                }
            }
        }

        return GeneratedWave(obstacles = obstacles, coins = coins)
    }
}

/**
 * Renders AAA 3D-extruded Subway Surfers obstacles with true 1-point perspective depth walls,
 * volumetric headlights, neon floor hazard glow, animated laser beams, and crisp action indicators.
 */
fun DrawScope.drawTrackObstacle3D(
    obstacle: TrackObstacleEntity,
    cx: Float,
    groundY: Float,
    laneWidth: Float,
    z: Float,
    timeSec: Float,
    palette: StageVisualPalette,
    spriteAtlas: RunnerSpriteAtlas = RunnerSpriteAtlas()
) {
    val depthScale = (0.24f + z.pow(1.25f) * 1.12f).coerceIn(0.22f, 1.52f)
    // العائق لازم يبان بلونه الكامل من أول ما يدخل الشاشة: كان بيتلاشى على أول ١٤٪
    // من المسافة، فاللاعب ما كانش بيشوفه غير متأخر. دلوقتي ٤٪ بس.
    val fade = ((z - 0.03f) / 0.04f).coerceIn(0f, 1f)
    val obsW = laneWidth * 0.90f
    // ظل تلامس ناعم تحت العائق — لون محايد من الباليت، مش توهج ملوّن
    drawOval(
        brush = Brush.radialGradient(
            colors = listOf(
                Color.Black.copy(alpha = (0.34f * fade).coerceIn(0.08f, 0.34f)),
                Color.Black.copy(alpha = (0.14f * fade).coerceIn(0.03f, 0.16f)),
                Color.Transparent
            ),
            center = Offset(cx, groundY + 2f * depthScale),
            radius = obsW * 0.62f
        ),
        topLeft = Offset(cx - obsW * 0.62f, groundY - 10f * depthScale),
        size = Size(obsW * 1.24f, 26f * depthScale)
    )

    // =========================================================================
    // عوائق مسطحة بألوان المرجع: كتب متراكمة، كوباية أقلام، بلوكات، ورف ورق.
    // مفيش سبرايتات واقعية ولا لمعة ولا 3D هنا — نفس عالم المسار المسطح.
    // =========================================================================
    val ink = palette.laneLineColor
    val page = Color(0xFFFFFDF7)

    when (obstacle.type) {
        ObstacleType.TALL_BLOCKER -> {
            // رصة كتب: لازم تغيّر المسار
            val bookW = obsW * 0.94f
            val bookH = 30f * depthScale
            val gap = 3f * depthScale
            val spineColors = listOf(Color(0xFFF9A8D4), Color(0xFFA5C8F5), Color(0xFFA7E0C8))
            for (k in 0 until 3) {
                val bw = bookW * (1f - k * 0.07f)
                val top = groundY - (bookH + gap) * (k + 1) + gap
                val left = cx - bw * 0.5f + (if (k == 2) bw * 0.03f else 0f)
                drawRoundRect(
                    color = spineColors[k].copy(alpha = fade),
                    topLeft = Offset(left, top),
                    size = Size(bw, bookH),
                    cornerRadius = CornerRadius(5f * depthScale, 5f * depthScale)
                )
                // كعب الكتاب (الورق) على اليمين
                drawRoundRect(
                    color = page.copy(alpha = 0.95f * fade),
                    topLeft = Offset(left + bw - 9f * depthScale, top + 4f * depthScale),
                    size = Size(6f * depthScale, bookH - 8f * depthScale),
                    cornerRadius = CornerRadius(2f * depthScale, 2f * depthScale)
                )
                drawRoundRect(
                    color = ink.copy(alpha = 0.18f * fade),
                    topLeft = Offset(left, top),
                    size = Size(bw, bookH),
                    cornerRadius = CornerRadius(5f * depthScale, 5f * depthScale),
                    style = Stroke(width = 1.6f * depthScale)
                )
            }
        }

        ObstacleType.LOW_BARRICADE -> {
            // كوباية أقلام: تنطّ فوقها
            val cupW = obsW * 0.52f
            val cupH = 34f * depthScale
            val cupTop = groundY - cupH
            // الأقلام الأول (ورا الكوباية)
            val pencilColors = listOf(Color(0xFFF9A8D4), Color(0xFFA7E0C8), Color(0xFFFDE8B0))
            for ((idx, pc) in pencilColors.withIndex()) {
                val px = cx + (idx - 1) * cupW * 0.26f
                val tilt = (idx - 1) * 3.2f * depthScale
                drawLine(
                    color = pc.copy(alpha = fade),
                    start = Offset(px, cupTop + 6f * depthScale),
                    end = Offset(px + tilt, cupTop - 34f * depthScale),
                    strokeWidth = 7f * depthScale,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = ink.copy(alpha = 0.55f * fade),
                    radius = 2.6f * depthScale,
                    center = Offset(px + tilt, cupTop - 34f * depthScale)
                )
            }
            val cup = Path().apply {
                moveTo(cx - cupW * 0.5f, cupTop)
                lineTo(cx + cupW * 0.5f, cupTop)
                lineTo(cx + cupW * 0.40f, groundY)
                lineTo(cx - cupW * 0.40f, groundY)
                close()
            }
            drawPath(cup, Color(0xFFF8A48F).copy(alpha = fade))
            drawPath(cup, ink.copy(alpha = 0.18f * fade), style = Stroke(width = 1.8f * depthScale))
            drawLine(
                color = page.copy(alpha = 0.75f * fade),
                start = Offset(cx - cupW * 0.42f, cupTop + 5f * depthScale),
                end = Offset(cx + cupW * 0.42f, cupTop + 5f * depthScale),
                strokeWidth = 3f * depthScale
            )
        }

        ObstacleType.TIRE_STACK -> {
            // بلوكات مركّبة: تنطّ فوقها
            val blockH = 26f * depthScale
            val blockColors = listOf(Color(0xFFA5C8F5), Color(0xFFF9A8D4), Color(0xFFA7E0C8))
            for (k in 0 until 3) {
                val bw = obsW * (0.62f - k * 0.05f)
                val left = cx - bw * 0.5f + (if (k % 2 == 0) -bw * 0.06f else bw * 0.06f)
                val top = groundY - blockH * (k + 1) - 2f * depthScale * k
                drawRoundRect(
                    color = blockColors[k].copy(alpha = fade),
                    topLeft = Offset(left, top),
                    size = Size(bw, blockH),
                    cornerRadius = CornerRadius(4f * depthScale, 4f * depthScale)
                )
                drawRoundRect(
                    color = ink.copy(alpha = 0.16f * fade),
                    topLeft = Offset(left, top),
                    size = Size(bw, blockH),
                    cornerRadius = CornerRadius(4f * depthScale, 4f * depthScale),
                    style = Stroke(width = 1.6f * depthScale)
                )
                // لمعة مسطحة على الوش العلوي
                drawRoundRect(
                    color = page.copy(alpha = 0.40f * fade),
                    topLeft = Offset(left + bw * 0.12f, top + blockH * 0.18f),
                    size = Size(bw * 0.34f, blockH * 0.16f),
                    cornerRadius = CornerRadius(2f * depthScale, 2f * depthScale)
                )
            }
        }

        ObstacleType.OVERHEAD_BEAM -> {
            // رف ورق فوق المسار: تتزحلق تحته
            val clearance = 62f * depthScale
            val boardH = 20f * depthScale
            val boardY = groundY - clearance - boardH
            val postW = 8f * depthScale
            for (side in listOf(-1f, 1f)) {
                val px = cx + side * obsW * 0.52f - (if (side > 0) postW else 0f)
                drawRoundRect(
                    color = Color(0xFFD9D2EE).copy(alpha = fade),
                    topLeft = Offset(px, boardY),
                    size = Size(postW, clearance + boardH),
                    cornerRadius = CornerRadius(3f * depthScale, 3f * depthScale)
                )
            }
            drawRoundRect(
                color = Color(0xFFFDE8B0).copy(alpha = fade),
                topLeft = Offset(cx - obsW * 0.58f, boardY),
                size = Size(obsW * 1.16f, boardH),
                cornerRadius = CornerRadius(5f * depthScale, 5f * depthScale)
            )
            drawRoundRect(
                color = ink.copy(alpha = 0.18f * fade),
                topLeft = Offset(cx - obsW * 0.58f, boardY),
                size = Size(obsW * 1.16f, boardH),
                cornerRadius = CornerRadius(5f * depthScale, 5f * depthScale),
                style = Stroke(width = 1.8f * depthScale)
            )
            // كتابين نايمين على الرف
            val flatColors = listOf(Color(0xFFA5C8F5), Color(0xFFF9A8D4))
            for ((idx, fc) in flatColors.withIndex()) {
                drawRoundRect(
                    color = fc.copy(alpha = fade),
                    topLeft = Offset(cx - obsW * 0.42f + idx * obsW * 0.44f, boardY - 9f * depthScale),
                    size = Size(obsW * 0.36f, 9f * depthScale),
                    cornerRadius = CornerRadius(3f * depthScale, 3f * depthScale)
                )
            }
        }
    }

    // سهم تلميح مسطح: فوق للعوائق اللي بتتنط، وتحت للعائق اللي بتتزحلق تحته.
    // رصة الكتب مش بتتنط ولا بتتزحلق — لازم تغيير مسار، فمفيش سهم عليها.
    if (z in 0.16f..0.86f && obstacle.type != ObstacleType.TALL_BLOCKER) {
        val pulse = 0.45f + 0.35f * sin(timeSec * 6f)
        val jumpTypes = obstacle.type == ObstacleType.LOW_BARRICADE || obstacle.type == ObstacleType.TIRE_STACK
        val hintH = when (obstacle.type) {
            ObstacleType.TALL_BLOCKER -> 88f
            ObstacleType.LOW_BARRICADE -> 70f
            ObstacleType.TIRE_STACK -> 78f
            ObstacleType.OVERHEAD_BEAM -> 62f
        } * depthScale
        val tipY = if (jumpTypes) groundY - hintH - 16f * depthScale else groundY - hintH * 0.55f
        val dir = if (jumpTypes) -1f else 1f
        val chevron = Path().apply {
            moveTo(cx - 13f * depthScale, tipY - dir * 8f * depthScale)
            lineTo(cx, tipY + dir * 8f * depthScale)
            lineTo(cx + 13f * depthScale, tipY - dir * 8f * depthScale)
        }
        drawPath(
            path = chevron,
            color = ink.copy(alpha = pulse * fade * 0.75f),
            style = Stroke(width = 3.2f * depthScale, cap = StrokeCap.Round)
        )
    }
}
