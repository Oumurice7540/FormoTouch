package com.formotouch.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.formotouch.app.model.*
import com.formotouch.app.ui.theme.FormoColors as C

private val HighRiskBg = Color(0xFF4A1818)

@Composable
fun Action(
    label: String,
    modifier: Modifier,
    color: Color = C.SurfaceElevated,
    border: BorderStroke? = null,
    talkbackDescription: String? = null,
    action: () -> Unit
) {
    val isDarkBg = color == C.SurfaceElevated || color == HighRiskBg
    Button(
        onClick = action,
        modifier = modifier
            .heightIn(min = 52.dp)
            .then(
                if (talkbackDescription != null) Modifier.semantics { contentDescription = talkbackDescription }
                else Modifier
            ),
        shape = RoundedCornerShape(14.dp),
        border = border,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = if (isDarkBg) Color.White else Color.Black
        )
    ) {
        Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun AccessibleControlDeck(s: FormoTouchUiState, choose: (PanelButtonTarget) -> Unit) {
    for (row in s.detectedTargets.chunked(3)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (target in row) {
                val active = target.id == s.selectedTargetId
                val bg = when {
                    active -> C.HighContrastYellow
                    target.isHighRisk -> HighRiskBg
                    else -> C.SurfaceElevated
                }
                val border = if (target.isHighRisk && !active) BorderStroke(2.dp, C.GateRed) else null
                val desc = if (target.isHighRisk) {
                    "${target.label}，高風險按鍵，禁止導引"
                } else {
                    "${target.label}，按鍵"
                }
                Action(
                    label = target.label + if (target.isHighRisk) " ⚠" else "",
                    modifier = Modifier.weight(1f),
                    color = bg,
                    border = border,
                    talkbackDescription = desc
                ) { choose(target) }
            }
        }
    }
}
