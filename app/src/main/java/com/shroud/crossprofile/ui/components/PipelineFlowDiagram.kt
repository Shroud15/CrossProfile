package com.shroud.crossprofile.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shroud.crossprofile.core.model.PersonBranchState
import com.shroud.crossprofile.core.model.PersonBranchStatus
import com.shroud.crossprofile.core.model.PipelineStage
import com.shroud.crossprofile.core.model.PipelineUiState
import com.shroud.crossprofile.core.model.SearchEngine

/**
 * Dynamic, theme-matched, non-overlapping branching pipeline diagram.
 *
 * - Root trunk (`Screenshot` -> `AI Call 1` -> `Fan-Out(N)`) splits vertically along a clean left spine
 *   so ANY number of people (e.g. 13 = 6 + 6 + 1, or 20+ = 6 + 6 + 6 + 2) stay neatly organized
 *   in concurrent waves of 6 with zero overlapping pipes.
 * - Uses CrossProfile's live Material 3 theme palette (`primary`, `secondary`, `tertiary`, `error`,
 *   `outlineVariant`) so Dynamic Color / Light / Dark themes stay seamlessly matched.
 * - Animates liquid flow streams + trailing particle dots along active pipes.
 * - On an OSINT miss, visually animates the fluid dot retreating from `OSINT` back to the fork
 *   junction and flowing down into the `Google / Brave` -> `AI Call 2` fallback pipe.
 * - When OSINT succeeds, the fallback pipe stays dimmed and dashed (strictly bypassed!).
 */
@Composable
fun DynamicPipelineFlowCard(
    state: PipelineUiState,
    engine: SearchEngine,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "pipelineLiquidFlow")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1650, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pipelinePulse"
    )

    val branches = state.personBranches
    val osintDoneCount = branches.count { it.status == PersonBranchStatus.OSINT_DONE }
    val fallbackCount = branches.count { it.tookFallbackPath }
    val activeCount = branches.count { it.isOsintActive || it.isFallbackActive }

    // 100% Material 3 Expressive theme-matched colors (tracks Dynamic Color, Light & Dark automatically)
    val primary = MaterialTheme.colorScheme.primary
    val osintColor = MaterialTheme.colorScheme.secondary
    val fallbackColor = MaterialTheme.colorScheme.tertiary
    val errorColor = MaterialTheme.colorScheme.error
    val idleLine = MaterialTheme.colorScheme.outlineVariant
    val nodeSurface = MaterialTheme.colorScheme.surfaceContainerLow

    val captureDone = PipelineStage.CAPTURING_SCREEN in state.completedStages
    val stage1Done = PipelineStage.EXTRACTING_NAME in state.completedStages
    val stage1Active = state.stage == PipelineStage.EXTRACTING_NAME && state.isRunning

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(26.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header + Wave summary pill
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Live Branching Pipeline",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = primary
                    )
                    Text(
                        text = if (branches.isEmpty()) {
                            "Waiting for AI Call 1 to detect people & branch out…"
                        } else {
                            "${branches.size} ${if (branches.size == 1) "pipeline" else "pipelines"} • waves of ${state.batchSize} concurrent"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (state.totalBatches > 0) {
                    StatusPill(
                        text = "Wave ${(state.currentBatchIndex + 1).coerceAtMost(state.totalBatches)}/${state.totalBatches}",
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                } else {
                    StatusPill(
                        text = if (state.isRunning) "Flowing" else "Ready",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Legend pills (compact, theme-matched)
            if (branches.isNotEmpty()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatusPill(
                        text = "OSINT: $osintDoneCount",
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    StatusPill(
                        text = "${engine.shortName}: $fallbackCount",
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                    if (activeCount > 0) {
                        StatusPill(
                            text = "Running: $activeCount",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Root trunk spine: Screenshot -> AI Call 1 -> Fan-Out(N), visibly feeding into left diverging rail
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (branches.isNotEmpty()) 38.dp else 28.dp)
                ) {
                    val y = 14.dp.toPx()
                    val x0 = size.width * 0.10f
                    val x1 = size.width * 0.50f
                    val x2 = size.width * 0.90f
                    val leftRailX = 5.dp.toPx()

                    val seg1Color = when {
                        captureDone -> osintColor
                        state.stage == PipelineStage.CAPTURING_SCREEN && state.isRunning -> primary
                        else -> idleLine
                    }
                    val seg2Color = when {
                        stage1Done -> osintColor
                        stage1Active -> primary
                        else -> idleLine
                    }

                    drawPipeLine(Offset(x0, y), Offset(x1, y), seg1Color)
                    drawPipeLine(Offset(x1, y), Offset(x2, y), seg2Color)

                    if (state.stage == PipelineStage.CAPTURING_SCREEN && state.isRunning) {
                        drawLiquidStream(Offset(x0, y), Offset(x1, y), primary, pulse, nodeSurface)
                    }
                    if (stage1Active) {
                        drawLiquidStream(Offset(x1, y), Offset(x2, y), primary, pulse, nodeSurface)
                    }

                    // Single unified trunk feeder dropping from Fan-Out(N) cleanly into the left diverging rail
                    if (branches.isNotEmpty()) {
                        val dropY = size.height - 6.dp.toPx()
                        val feeder = Path().apply {
                            moveTo(x2, y)
                            lineTo(x2, dropY)
                            lineTo(leftRailX, dropY)
                            lineTo(leftRailX, size.height)
                        }
                        drawPath(
                            path = feeder,
                            color = primary.copy(alpha = 0.85f),
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                        )
                        if (activeCount > 0) {
                            drawOrb(Offset(x2 + (leftRailX - x2) * pulse, dropY), primary, nodeSurface, radiusDp = 2.5f)
                        }
                    }

                    drawNode(Offset(x0, y), if (captureDone) osintColor else primary, nodeSurface)
                    drawNode(
                        Offset(x1, y),
                        when {
                            stage1Done -> osintColor
                            stage1Active -> primary
                            else -> idleLine
                        },
                        nodeSurface
                    )
                    drawNode(
                        Offset(x2, y),
                        when {
                            branches.isNotEmpty() -> primary
                            stage1Done -> osintColor
                            else -> idleLine
                        },
                        nodeSurface
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Screenshot", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("AI Call 1", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = if (branches.isEmpty()) "Branch" else "Branch (${branches.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (branches.isNotEmpty()) primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Clean non-overlapping vertical trunk splitting into concurrent waves of 6
            if (branches.isNotEmpty()) {
                val grouped = branches.groupBy { it.batchIndex }.toSortedMap()
                val lastBatchIdx = grouped.keys.maxOrNull() ?: 0

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    grouped.forEach { (batchIdx, waveBranches) ->
                        val startNum = (waveBranches.minOfOrNull { it.index } ?: 0) + 1
                        val endNum = (waveBranches.maxOfOrNull { it.index } ?: 0) + 1
                        val waveActive = waveBranches.any { it.isOsintActive || it.isFallbackActive }
                        val waveDone = waveBranches.all { it.isTerminal }
                        val waveLabel = if (startNum == endNum) "Person $startNum" else "People $startNum–$endNum"
                        val spineColor = when {
                            waveDone -> osintColor
                            waveActive -> primary
                            else -> idleLine
                        }

                        // Wave header
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Wave ${batchIdx + 1}/${grouped.size} • $waveLabel",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = when {
                                    waveActive -> primary
                                    waveDone -> osintColor
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Text(
                                text = when {
                                    waveDone -> "Done"
                                    waveActive -> "${waveBranches.size} concurrent"
                                    else -> if (batchIdx == 0) "Queued" else "After wave $batchIdx"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when {
                                    waveDone -> osintColor
                                    waveActive -> primary
                                    else -> MaterialTheme.colorScheme.outline
                                }
                            )
                        }

                        // Each lane sits beside a clean vertical trunk rail so pipes NEVER overlap
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            waveBranches.forEachIndexed { idxInWave, branch ->
                                val isLastOverall = batchIdx == lastBatchIdx && idxInWave == waveBranches.lastIndex
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Left vertical diverging trunk rail + horizontal tee arm
                                    Canvas(
                                        modifier = Modifier
                                            .width(16.dp)
                                            .height(92.dp)
                                    ) {
                                        val railX = 5.dp.toPx()
                                        val midY = size.height * 0.5f
                                        val isFirstOverall = batchIdx == 0 && idxInWave == 0
                                        val armColor = when {
                                            branch.status == PersonBranchStatus.OSINT_DONE -> osintColor
                                            branch.tookFallbackPath -> fallbackColor
                                            branch.isOsintActive -> primary
                                            else -> idleLine
                                        }
                                        drawLine(
                                            color = spineColor.copy(alpha = if (waveActive) 0.9f else 0.60f),
                                            start = Offset(railX, if (isFirstOverall) midY else 0f),
                                            end = Offset(railX, if (isLastOverall) midY else size.height),
                                            strokeWidth = 2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                        // Top stem upward into root Fan-Out header for very first branch
                                        if (isFirstOverall) {
                                            drawLine(
                                                color = primary.copy(alpha = 0.85f),
                                                start = Offset(railX, 0f),
                                                end = Offset(railX, midY),
                                                strokeWidth = 2.dp.toPx(),
                                                cap = StrokeCap.Round
                                            )
                                        }
                                        drawLine(
                                            color = armColor,
                                            start = Offset(railX, midY),
                                            end = Offset(size.width, midY),
                                            strokeWidth = 2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                        if (branch.isOsintActive || branch.isFallbackActive) {
                                            drawOrb(Offset(railX + (size.width - railX) * pulse, midY), armColor, nodeSurface, radiusDp = 2.6f)
                                        }
                                    }

                                    Box(modifier = Modifier.weight(1f)) {
                                        PersonBranchDiagramCard(
                                            branch = branch,
                                            engine = engine,
                                            pulse = pulse,
                                            primary = primary,
                                            osintColor = osintColor,
                                            fallbackColor = fallbackColor,
                                            errorColor = errorColor,
                                            idleLine = idleLine,
                                            nodeSurface = nodeSurface
                                        )
                                    }

                                    // Right vertical converging trunk rail merging every branch into the single endpoint pipe
                                    Canvas(
                                        modifier = Modifier
                                            .width(16.dp)
                                            .height(92.dp)
                                    ) {
                                        val railX = size.width - 5.dp.toPx()
                                        val midY = size.height * 0.5f
                                        val isFirstOverall = batchIdx == 0 && idxInWave == 0
                                        val outColor = when {
                                            branch.status == PersonBranchStatus.OSINT_DONE -> osintColor
                                            branch.status == PersonBranchStatus.FALLBACK_DONE -> fallbackColor
                                            branch.status == PersonBranchStatus.FAILED -> errorColor
                                            else -> idleLine
                                        }
                                        drawLine(
                                            color = outColor,
                                            start = Offset(0f, midY),
                                            end = Offset(railX, midY),
                                            strokeWidth = 2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                        drawLine(
                                            color = when {
                                                waveDone -> osintColor
                                                waveActive -> primary.copy(alpha = 0.7f)
                                                else -> idleLine.copy(alpha = 0.55f)
                                            },
                                            start = Offset(railX, if (isFirstOverall) midY else 0f),
                                            end = Offset(railX, size.height),
                                            strokeWidth = 2.dp.toPx(),
                                            cap = StrokeCap.Round
                                        )
                                        if (branch.isTerminal) {
                                            drawOrb(Offset(railX * pulse, midY), outColor.copy(alpha = 0.75f), nodeSurface, radiusDp = 2.2f)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Single unified converging endpoint pipeline (Merge(N) -> Validate & Dedup -> Bubble / App)
                val allTerminal = branches.all { it.isTerminal }
                val mergeActive = state.stage == PipelineStage.IDENTIFYING_USERNAME ||
                    state.stage == PipelineStage.VALIDATING_DESTINATION ||
                    state.stage == PipelineStage.OPENING_PROFILE
                val mergeDone = state.stage == PipelineStage.COMPLETED
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                    ) {
                        val y = size.height * 0.62f
                        val x0 = size.width * 0.10f
                        val x1 = size.width * 0.50f
                        val x2 = size.width * 0.90f
                        val rightRailX = size.width - 5.dp.toPx()

                        // Drop connector from the right converging manifold into Merge node (x2 -> y)
                        val manifoldPath = Path().apply {
                            moveTo(rightRailX, 0f)
                            lineTo(rightRailX, y)
                            lineTo(x2, y)
                        }
                        drawPath(
                            path = manifoldPath,
                            color = when {
                                mergeDone || allTerminal -> osintColor
                                mergeActive -> primary
                                else -> idleLine
                            },
                            style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                        )

                        val segEndColor = when {
                            mergeDone -> osintColor
                            mergeActive -> primary
                            allTerminal -> osintColor
                            else -> idleLine
                        }
                        drawPipeLine(Offset(x2, y), Offset(x1, y), segEndColor)
                        drawPipeLine(Offset(x1, y), Offset(x0, y), if (mergeDone) osintColor else if (mergeActive) primary else idleLine)

                        if (mergeActive && state.isRunning) {
                            drawLiquidStream(Offset(x2, y), Offset(x1, y), primary, pulse, nodeSurface)
                            drawLiquidStream(Offset(x1, y), Offset(x0, y), primary, pulse, nodeSurface)
                        } else if (mergeDone) {
                            drawOrb(Offset(x2 + (x0 - x2) * pulse, y), osintColor.copy(alpha = 0.7f), nodeSurface, radiusDp = 2.5f)
                        }

                        drawNode(Offset(x2, y), if (allTerminal || mergeDone) osintColor else if (mergeActive) primary else idleLine, nodeSurface)
                        drawNode(Offset(x1, y), if (mergeDone) osintColor else if (mergeActive) primary else idleLine, nodeSurface)
                        drawNode(Offset(x0, y), if (mergeDone) osintColor else idleLine, nodeSurface)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Bubble / App",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (mergeDone) osintColor else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text("Validate & Rank", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "Merge (${branches.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (allTerminal || mergeDone) osintColor else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonBranchDiagramCard(
    branch: PersonBranchState,
    engine: SearchEngine,
    pulse: Float,
    primary: Color,
    osintColor: Color,
    fallbackColor: Color,
    errorColor: Color,
    idleLine: Color,
    nodeSurface: Color
) {
    val pillBg = when (branch.status) {
        PersonBranchStatus.OSINT_DONE -> MaterialTheme.colorScheme.secondaryContainer
        PersonBranchStatus.FALLBACK_DONE,
        PersonBranchStatus.REROUTING_TO_FALLBACK,
        PersonBranchStatus.FALLBACK_SEARCHING,
        PersonBranchStatus.FALLBACK_AI -> MaterialTheme.colorScheme.tertiaryContainer
        PersonBranchStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
        PersonBranchStatus.QUEUED -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val pillFg = when (branch.status) {
        PersonBranchStatus.OSINT_DONE -> MaterialTheme.colorScheme.onSecondaryContainer
        PersonBranchStatus.FALLBACK_DONE,
        PersonBranchStatus.REROUTING_TO_FALLBACK,
        PersonBranchStatus.FALLBACK_SEARCHING,
        PersonBranchStatus.FALLBACK_AI -> MaterialTheme.colorScheme.onTertiaryContainer
        PersonBranchStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
        PersonBranchStatus.QUEUED -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "#${branch.index + 1} ${branch.personName}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                StatusPill(
                    text = branch.status.label,
                    containerColor = pillBg,
                    contentColor = pillFg
                )
            }

            // Compact non-overlapping 2-path fluid fork:
            //   Junction -> (TOP) OSINT (Wiki -> Pivot) -> End
            //   Junction -> (BOT) Fallback (Google/Brave -> AI Call 2) -> End
            //   On OSINT miss, liquid dot smoothly RETREATS back to Junction then flows down to Fallback!
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                val w = size.width
                val h = size.height
                val midY = h * 0.50f
                val topY = h * 0.22f
                val botY = h * 0.78f

                val pFork = Offset(w * 0.05f, midY)
                val pWiki = Offset(w * 0.34f, topY)
                val pPivot = Offset(w * 0.64f, topY)
                val pSearch = Offset(w * 0.38f, botY)
                val pAi2 = Offset(w * 0.68f, botY)
                val pEnd = Offset(w * 0.95f, midY)

                val pipeW = 3.2.dp.toPx()
                val dashedBypass = PathEffect.dashPathEffect(floatArrayOf(9f, 7f), 0f)

                val osintSucceeded = branch.status == PersonBranchStatus.OSINT_DONE
                val fallbackTaken = branch.tookFallbackPath
                val botActive = branch.status == PersonBranchStatus.FALLBACK_SEARCHING ||
                    branch.status == PersonBranchStatus.FALLBACK_AI
                val botDone = branch.status == PersonBranchStatus.FALLBACK_DONE

                // --- TOP PIPE: OSINT (Wikidata -> Pivot) ---
                val topEntryColor = when {
                    osintSucceeded -> osintColor
                    fallbackTaken -> fallbackColor.copy(alpha = 0.55f)
                    branch.status == PersonBranchStatus.OSINT_WIKIDATA -> primary
                    branch.status == PersonBranchStatus.OSINT_PIVOT -> osintColor
                    else -> idleLine
                }
                val topMidColor = when {
                    osintSucceeded -> osintColor
                    fallbackTaken -> fallbackColor.copy(alpha = 0.50f)
                    branch.status == PersonBranchStatus.OSINT_PIVOT -> primary
                    else -> idleLine
                }
                val topExitColor = when {
                    osintSucceeded -> osintColor
                    else -> idleLine.copy(alpha = if (fallbackTaken) 0.28f else 0.55f)
                }

                // Soft track background + colored pipe
                drawPath(cubicBetween(pFork, pWiki), idleLine.copy(alpha = 0.25f), style = Stroke(pipeW + 2.dp.toPx(), cap = StrokeCap.Round))
                drawPath(cubicBetween(pFork, pWiki), topEntryColor, style = Stroke(pipeW, cap = StrokeCap.Round))
                drawLine(idleLine.copy(alpha = 0.25f), pWiki, pPivot, strokeWidth = pipeW + 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(topMidColor, pWiki, pPivot, strokeWidth = pipeW, cap = StrokeCap.Round)
                drawPath(
                    cubicBetween(pPivot, pEnd),
                    topExitColor,
                    style = Stroke(
                        pipeW,
                        cap = StrokeCap.Round,
                        pathEffect = if (fallbackTaken) dashedBypass else null
                    )
                )

                // --- BOTTOM PIPE: Fallback (Google/Brave -> AI Call 2) ---
                val botColor = when {
                    botDone -> fallbackColor
                    botActive -> fallbackColor
                    fallbackTaken -> fallbackColor.copy(alpha = 0.72f)
                    else -> idleLine.copy(alpha = 0.42f)
                }
                val botEffect = if (fallbackTaken) null else dashedBypass
                val botWidth = if (fallbackTaken) pipeW else 2.dp.toPx()

                drawPath(cubicBetween(pFork, pSearch), botColor, style = Stroke(botWidth, cap = StrokeCap.Round, pathEffect = botEffect))
                drawLine(botColor, pSearch, pAi2, strokeWidth = botWidth, cap = StrokeCap.Round, pathEffect = botEffect)
                drawPath(cubicBetween(pAi2, pEnd), botColor, style = Stroke(botWidth, cap = StrokeCap.Round, pathEffect = botEffect))

                // --- LIQUID & PARTICLE DOT ANIMATIONS ---
                when (branch.status) {
                    PersonBranchStatus.OSINT_WIKIDATA -> {
                        drawLiquidCubic(pFork, pWiki, primary, pulse, nodeSurface)
                    }
                    PersonBranchStatus.OSINT_PIVOT -> {
                        drawLiquidStream(pWiki, pPivot, primary, pulse, nodeSurface)
                    }
                    PersonBranchStatus.OSINT_DONE -> {
                        // Gentle completed liquid shimmer from Fork -> End along top OSINT pipe
                        val pos = when {
                            pulse < 0.33f -> sampleCubicBetween(pFork, pWiki, pulse / 0.33f)
                            pulse < 0.66f -> Offset(pWiki.x + (pPivot.x - pWiki.x) * ((pulse - 0.33f) / 0.33f), topY)
                            else -> sampleCubicBetween(pPivot, pEnd, (pulse - 0.66f) / 0.34f)
                        }
                        drawOrb(pos, osintColor.copy(alpha = 0.65f), nodeSurface, radiusDp = 2.6f)
                    }
                    PersonBranchStatus.REROUTING_TO_FALLBACK -> {
                        // Explicit retreat animation: dot travels BACK from OSINT Pivot -> Fork -> down to Fallback!
                        if (pulse < 0.5f) {
                            val tBack = pulse / 0.5f
                            val pos = if (tBack < 0.5f) {
                                val u = tBack / 0.5f
                                Offset(pPivot.x + (pWiki.x - pPivot.x) * u, topY)
                            } else {
                                val u = (tBack - 0.5f) / 0.5f
                                sampleCubicBetween(pWiki, pFork, u)
                            }
                            drawOrb(pos, fallbackColor, nodeSurface, radiusDp = 3.8f)
                        } else {
                            val tDown = (pulse - 0.5f) / 0.5f
                            drawLiquidCubic(pFork, pSearch, fallbackColor, tDown, nodeSurface)
                        }
                    }
                    PersonBranchStatus.FALLBACK_SEARCHING -> {
                        drawLiquidStream(pSearch, pAi2, fallbackColor, pulse, nodeSurface)
                    }
                    PersonBranchStatus.FALLBACK_AI -> {
                        drawLiquidCubic(pAi2, pEnd, fallbackColor, pulse, nodeSurface)
                    }
                    PersonBranchStatus.FALLBACK_DONE -> {
                        val pos = when {
                            pulse < 0.33f -> sampleCubicBetween(pFork, pSearch, pulse / 0.33f)
                            pulse < 0.66f -> Offset(pSearch.x + (pAi2.x - pSearch.x) * ((pulse - 0.33f) / 0.33f), botY)
                            else -> sampleCubicBetween(pAi2, pEnd, (pulse - 0.66f) / 0.34f)
                        }
                        drawOrb(pos, fallbackColor.copy(alpha = 0.65f), nodeSurface, radiusDp = 2.6f)
                    }
                    else -> Unit
                }

                // --- NODES ---
                drawNode(pFork, if (branch.status == PersonBranchStatus.QUEUED) idleLine else primary, nodeSurface, radiusDp = 3.8f)
                drawNode(
                    pWiki,
                    when {
                        branch.wikidataHits > 0 || osintSucceeded -> osintColor
                        branch.status == PersonBranchStatus.OSINT_WIKIDATA -> primary
                        fallbackTaken -> fallbackColor.copy(alpha = 0.6f)
                        else -> idleLine
                    },
                    nodeSurface,
                    radiusDp = 3.6f
                )
                drawNode(
                    pPivot,
                    when {
                        branch.pivotHits > 0 || osintSucceeded -> osintColor
                        branch.status == PersonBranchStatus.OSINT_PIVOT -> primary
                        fallbackTaken -> fallbackColor.copy(alpha = 0.6f)
                        else -> idleLine
                    },
                    nodeSurface,
                    radiusDp = 3.6f
                )
                drawNode(
                    pSearch,
                    when {
                        botActive || botDone -> fallbackColor
                        fallbackTaken -> fallbackColor.copy(alpha = 0.7f)
                        else -> idleLine.copy(alpha = 0.45f)
                    },
                    nodeSurface,
                    radiusDp = 3.6f
                )
                drawNode(
                    pAi2,
                    when {
                        branch.status == PersonBranchStatus.FALLBACK_AI || botDone -> fallbackColor
                        else -> idleLine.copy(alpha = if (fallbackTaken) 0.7f else 0.45f)
                    },
                    nodeSurface,
                    radiusDp = 3.6f
                )
                drawNode(
                    pEnd,
                    when {
                        osintSucceeded -> osintColor
                        botDone -> fallbackColor
                        branch.status == PersonBranchStatus.FAILED -> errorColor
                        else -> idleLine
                    },
                    nodeSurface,
                    radiusDp = 4.0f
                )
            }

            // Compact inline labels under fork canvas
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "OSINT: W ${branch.wikidataHits} · P ${branch.pivotHits}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (branch.status == PersonBranchStatus.OSINT_DONE) osintColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = when {
                        branch.tookFallbackPath -> "${engine.shortName}→AI: ${branch.fallbackHits}"
                        branch.status == PersonBranchStatus.OSINT_DONE -> "${engine.shortName} bypassed"
                        else -> "${engine.shortName} standby"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (branch.tookFallbackPath) fallbackColor else MaterialTheme.colorScheme.outline
                )
            }

            Text(
                text = branch.detail,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun cubicBetween(start: Offset, end: Offset): Path {
    val midX = (start.x + end.x) / 2f
    return Path().apply {
        moveTo(start.x, start.y)
        cubicTo(midX, start.y, midX, end.y, end.x, end.y)
    }
}

private fun sampleCubicBetween(start: Offset, end: Offset, t: Float): Offset {
    val midX = (start.x + end.x) / 2f
    return sampleCubic(start, Offset(midX, start.y), Offset(midX, end.y), end, t)
}

private fun sampleCubic(p0: Offset, p1: Offset, p2: Offset, p3: Offset, rawT: Float): Offset {
    val t = rawT.coerceIn(0f, 1f)
    val u = 1f - t
    val x = u * u * u * p0.x + 3f * u * u * t * p1.x + 3f * u * t * t * p2.x + t * t * t * p3.x
    val y = u * u * u * p0.y + 3f * u * u * t * p1.y + 3f * u * t * t * p2.y + t * t * t * p3.y
    return Offset(x, y)
}

private fun DrawScope.drawPipeLine(start: Offset, end: Offset, color: Color) {
    drawLine(color.copy(alpha = 0.25f), start, end, strokeWidth = 5.5.dp.toPx(), cap = StrokeCap.Round)
    drawLine(color, start, end, strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
}

private fun DrawScope.drawLiquidStream(
    start: Offset,
    end: Offset,
    color: Color,
    pulse: Float,
    surface: Color
) {
    val headT = pulse.coerceIn(0f, 1f)
    val tailT = (headT - 0.34f).coerceAtLeast(0f)
    val tail = Offset(start.x + (end.x - start.x) * tailT, start.y + (end.y - start.y) * tailT)
    val head = Offset(start.x + (end.x - start.x) * headT, start.y + (end.y - start.y) * headT)
    drawLine(
        brush = Brush.linearGradient(listOf(color.copy(alpha = 0.08f), color), start = tail, end = head),
        start = tail,
        end = head,
        strokeWidth = 4.2.dp.toPx(),
        cap = StrokeCap.Round
    )
    // Trailing particle dots
    listOf(0.10f, 0.22f).forEachIndexed { idx, offset ->
        val dt = (headT - offset).coerceAtLeast(0f)
        if (headT > offset) {
            val dotPos = Offset(start.x + (end.x - start.x) * dt, start.y + (end.y - start.y) * dt)
            drawCircle(color = color.copy(alpha = if (idx == 0) 0.7f else 0.4f), radius = (2.4f - idx * 0.6f).dp.toPx(), center = dotPos)
        }
    }
    drawOrb(head, color, surface, radiusDp = 3.8f)
}

private fun DrawScope.drawLiquidCubic(
    start: Offset,
    end: Offset,
    color: Color,
    pulse: Float,
    surface: Color
) {
    val headT = pulse.coerceIn(0f, 1f)
    val steps = 3
    for (i in steps downTo 1) {
        val dt = (headT - i * 0.09f).coerceAtLeast(0f)
        if (headT > i * 0.09f) {
            val p = sampleCubicBetween(start, end, dt)
            drawCircle(
                color = color.copy(alpha = (0.75f - i * 0.18f).coerceAtLeast(0.15f)),
                radius = (3.4f - i * 0.55f).dp.toPx(),
                center = p
            )
        }
    }
    drawOrb(sampleCubicBetween(start, end, headT), color, surface, radiusDp = 3.8f)
}

private fun DrawScope.drawNode(center: Offset, color: Color, surface: Color, radiusDp: Float = 4.2f) {
    drawCircle(color = surface, radius = (radiusDp + 1.4f).dp.toPx(), center = center)
    drawCircle(color = color, radius = radiusDp.dp.toPx(), center = center)
}

private fun DrawScope.drawOrb(center: Offset, color: Color, surface: Color, radiusDp: Float = 4.0f) {
    drawCircle(color = color.copy(alpha = 0.28f), radius = (radiusDp + 3.2f).dp.toPx(), center = center)
    drawCircle(color = color, radius = radiusDp.dp.toPx(), center = center)
    drawCircle(color = surface, radius = (radiusDp * 0.40f).dp.toPx(), center = center)
}
