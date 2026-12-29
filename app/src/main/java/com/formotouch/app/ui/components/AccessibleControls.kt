package com.formotouch.app.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.formotouch.app.model.*
import com.formotouch.app.ui.theme.FormoColors as C

@Composable fun Action(label: String, modifier: Modifier, color: Color = C.SurfaceElevated, action: () -> Unit) {
    Button(onClick=action,modifier=modifier.heightIn(min=52.dp),shape=RoundedCornerShape(14.dp),
        contentPadding=PaddingValues(8.dp),
        colors=ButtonDefaults.buttonColors(containerColor=color,contentColor=if(color==C.SurfaceElevated) Color.White else Color.Black)) {
        Text(label,fontSize=18.sp,fontWeight=FontWeight.Bold)
    }
}
@Composable fun AccessibleControlDeck(s: FormoTouchUiState, choose:(PanelButtonTarget)->Unit) {
    for (row in s.detectedTargets.chunked(3)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            for (target in row) {
                val active = target.id == s.selectedTargetId
                Action(target.label + if (target.isHighRisk) " ⚠" else "", Modifier.weight(1f),
                    if (active) C.HighContrastYellow else C.SurfaceElevated) { choose(target) }
            }
        }
    }
}
