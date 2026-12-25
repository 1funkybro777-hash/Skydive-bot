package dev.skydive.agent.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.skydive.agent.agent.AgentSessionController
import dev.skydive.agent.model.AgentState
import dev.skydive.agent.model.AnnotationKind
import dev.skydive.agent.model.InputMode
import dev.skydive.agent.model.ReviewVerdict
import dev.skydive.agent.runtime.SkydiveRuntime
import dev.skydive.agent.ui.theme.SkydiveTheme

@Composable
fun OverlayHud(
    controller: AgentSessionController,
    onDrag: (Float, Float) -> Unit,
) {
    val ui by SkydiveRuntime.ui.collectAsState()
    var draft by remember { mutableStateOf("") }
    SkydiveTheme {
        Column(
            modifier = Modifier
                .widthIn(min = 220.dp, max = 300.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Color(0xF2141C2E))
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            onDrag(drag.x, drag.y)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(stateColor(ui.agentState)),
                )
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text("Skydive", color = Color.White, fontSize = 14.sp)
                    Text(ui.agentState.name, color = Color(0xFFB7C3D9), fontSize = 11.sp)
                }
                TextButton(onClick = { controller.stop("Emergency stop") }) {
                    Text("STOP", color = Color(0xFFFF6B6B))
                }
            }
            Text(ui.statusLine, color = Color(0xFFD5DEEE), fontSize = 12.sp)
            ui.lastVerdict?.let { verdict ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Review: ${verdictLabel(verdict)}",
                    color = verdictColor(verdict),
                    fontSize = 12.sp,
                )
            }
            ui.pendingConfirmation?.let { pending ->
                Spacer(Modifier.height(8.dp))
                Text(pending.reason, color = Color(0xFFFFD28A), fontSize = 12.sp)
                Text(pending.action.summary, color = Color.White, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { controller.confirmPending(true) }) { Text("Confirm") }
                    Button(
                        onClick = { controller.confirmPending(false) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF5A2430)),
                    ) { Text("Deny") }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(onClick = { controller.togglePause() }) {
                    Text(if (ui.agentState == AgentState.Paused) "Start" else "Pause")
                }
                Button(onClick = {
                    val next = if (ui.inputMode == InputMode.Voice) InputMode.Text else InputMode.Voice
                    controller.setInputMode(next)
                }) {
                    Text(if (ui.inputMode == InputMode.Voice) "Voice" else "Text")
                }
            }
            if (ui.inputMode == InputMode.Text || ui.pendingConfirmation == null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        singleLine = true,
                        cursorBrush = SolidColor(Color.White),
                        textStyle = TextStyle(color = Color.White, fontSize = 13.sp),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0B1220))
                            .padding(8.dp),
                        decorationBox = { inner ->
                            if (draft.isEmpty()) {
                                Text("Ask Skydive…", color = Color(0xFF7E8BA3), fontSize = 13.sp)
                            }
                            inner()
                        },
                    )
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = {
                        controller.submitText(draft)
                        draft = ""
                    }) { Text("Send") }
                }
            }
            if (ui.inputMode == InputMode.Voice) {
                TextButton(onClick = { controller.requestVoiceTurn() }) {
                    Text("Speak", color = Color(0xFF7CDBFF))
                }
            }
        }
    }
}

@Composable
fun AnnotationLayer() {
    val ui by SkydiveRuntime.ui.collectAsState()
    val annotation = ui.annotation
    Canvas(Modifier.fillMaxSize()) {
        if (annotation == null) return@Canvas
        val center = Offset(annotation.xPx, annotation.yPx)
        val color = if (annotation.kind == AnnotationKind.Highlight) Color(0xFFFFC857) else Color(0xFF7CDBFF)
        drawCircle(color = color.copy(alpha = 0.18f), radius = 46f, center = center)
        drawCircle(color = color, radius = 46f, center = center, style = Stroke(width = 5f))
        drawCircle(color = color, radius = 6f, center = center)
    }
}

private fun stateColor(state: AgentState): Color = when (state) {
    AgentState.Idle -> Color(0xFF8A94A6)
    AgentState.Listening -> Color(0xFF7CDBFF)
    AgentState.Thinking -> Color(0xFFFFC857)
    AgentState.Acting -> Color(0xFF7DFFB3)
    AgentState.Paused -> Color(0xFFB7C3D9)
    AgentState.AwaitingConfirmation -> Color(0xFFFF8A65)
}

private fun verdictLabel(verdict: ReviewVerdict): String = when (verdict) {
    ReviewVerdict.Approved -> "Approved"
    ReviewVerdict.NeedsConfirmation -> "Needs Confirmation"
    ReviewVerdict.Retry -> "Retry"
    ReviewVerdict.LoopDetected -> "Loop Detected"
}

private fun verdictColor(verdict: ReviewVerdict): Color = when (verdict) {
    ReviewVerdict.Approved -> Color(0xFF7DFFB3)
    ReviewVerdict.NeedsConfirmation -> Color(0xFFFFD28A)
    ReviewVerdict.Retry -> Color(0xFFFFC857)
    ReviewVerdict.LoopDetected -> Color(0xFFFF8A65)
}
