package com.formotouch.app.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.lifecycle.*
import androidx.lifecycle.compose.*
import com.formotouch.app.model.*
import com.formotouch.app.ui.components.*
import com.formotouch.app.ui.theme.FormoColors as C
import com.formotouch.app.viewmodel.FormoTouchViewModel

@Composable fun FormoTouchScreen(viewModel: FormoTouchViewModel) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val s by viewModel.uiState.collectAsStateWithLifecycle()
    fun granted() = ContextCompat.checkSelfPermission(ctx,Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var permission by remember { mutableStateOf(granted()) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permission=it }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> { permission=granted(); viewModel.onResume() }
                Lifecycle.Event.ON_PAUSE -> viewModel.onPause()
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer); viewModel.onPause() }
    }
    Column(Modifier.fillMaxSize().background(C.SurfaceDark).safeDrawingPadding().padding(horizontal=16.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min=64.dp),verticalAlignment=Alignment.CenterVertically) {
            Text(if(s.demo) "指界  FormoTouch" else "指界", Modifier.weight(1f).semantics { heading() }, C.HighContrastYellow,
                fontSize=21.sp,fontWeight=FontWeight.Black)
            if(!s.demo) CalibrationControl(viewModel, !s.isScanningOcr && !s.waiting && s.selectedTargetId==null)
            TextButton(onClick=viewModel::switchMode) {
                Text(if(s.demo) "回到相機" else "離線練習",color=C.ElectricCyan,fontSize=17.sp)
            }
        }
        if (!permission && !s.demo) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.Center) {
                Text("找到按鍵，\n再決定何時輕點。",color=Color.White,fontSize=32.sp,lineHeight=44.sp,fontWeight=FontWeight.Bold)
                Spacer(Modifier.height(22.dp))
                Text("讓鏡頭正對面板，先移開手。選擇文字後，依語音、提示音與震動移動食指。\n\n影像在手機內處理。請先用模擬面板練習，勿用於付款、加熱或醫療操作。",color=C.MutedLight,fontSize=19.sp,lineHeight=31.sp)
                Spacer(Modifier.height(32.dp))
                Action("開啟相機",Modifier.fillMaxWidth(),C.HighContrastYellow) { request.launch(Manifest.permission.CAMERA) }
                Spacer(Modifier.height(12.dp))
                Action("不用相機，先練習",Modifier.fillMaxWidth()) { viewModel.switchMode() }
            }
            return@Column
        }
        val selected = s.selectedTarget
        val accent = when {
            selected == null -> C.ElectricCyan
            s.guidance.gateStatus == GateStatus.RED -> Color(0xFFFF8783)
            s.guidance.gateStatus == GateStatus.YELLOW -> C.GateYellow
            else -> C.GateGreen
        }
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(if(s.demo) "練習模式 v2.0 / ${s.practiceScenario.labelZh}" else if (viewModel.s25) "S25 / ${s.trackingMode.labelZh}" else "相機 v2.0 / ${s.trackingMode.labelZh}",
                Modifier.weight(1f),color=C.MutedLight,fontSize=14.sp)
            TextButton(onClick=viewModel::cycleAudioRouting, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(
                    when (s.audioRouting) {
                        AudioRoutingMode.AUTO_SMART -> if (s.headsetConnected) "智慧：耳機中" else "智慧：外放"
                        AudioRoutingMode.EARPIECE_FIRST -> if (s.headsetConnected) "耳機導引中" else "靜音+震動"
                        AudioRoutingMode.SPEAKER_ALLOWED -> "外放語音"
                        AudioRoutingMode.HAPTIC_ONLY -> "純震動"
                    },
                    color = if (s.headsetConnected || s.audioRouting == AudioRoutingMode.AUTO_SMART || s.audioRouting == AudioRoutingMode.SPEAKER_ALLOWED) C.GateGreen else C.GateYellow,
                    fontSize = 14.sp
                )
            }
            TextButton(onClick=viewModel::toggleDebugOverlay, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if(s.isDebugOverlayEnabled) "隱藏標記" else "顯示標記", fontSize=14.sp)
            }
        }
        Box(Modifier.fillMaxWidth().weight(1.2f).clip(RoundedCornerShape(20.dp)).background(Color.Black),contentAlignment=Alignment.Center) {
            if (!s.demo) {
                CameraPreviewSection(
                    s,
                    viewModel.dualTrackAnalyzer,
                    viewModel::selectTargetAtNormalizedPoint,
                    onCameraError = viewModel::reportCameraError,
                    modifier = Modifier.fillMaxSize()
                )
            } else s.practicePanel?.let { panel ->
                Box(Modifier.aspectRatio(1f).pointerInput(selected?.id) {
                    detectTapGestures { tap ->
                        val p = NormalizedPoint(tap.x/size.width,tap.y/size.height)
                        if (selected == null) viewModel.selectTargetAtNormalizedPoint(p) else viewModel.movePractice(p)
                    }
                }) {
                    Image(panel.asImageBitmap(),"洗衣機模擬面板，亦可使用下方清單",Modifier.fillMaxSize())
                    DebugOverlayCanvas(s,Modifier.fillMaxSize())
                }
            }
            if (s.isScanningOcr) CircularProgressIndicator()
        }
        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Spacer(Modifier.height(3.dp))
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(selected?.let { "目標  ${it.label}" } ?: "選擇目標",Modifier.weight(1f),color=Color.White,fontWeight=FontWeight.Bold,fontSize=19.sp)
                Text(if (selected==null) "待命" else s.guidance.zone.labelZh,color=accent,fontWeight=FontWeight.Bold,fontSize=17.sp)
            }
            Text(s.statusBannerText,color=accent,fontSize=21.sp,lineHeight=27.sp,fontWeight=FontWeight.Bold)
            if (!s.demo && !s.isScanningOcr) {
                val alignment=s.telemetry.alignment
                val label=when {
                    alignment?.issue != null -> "正在重新定位，請讓按鍵與外框入鏡"
                    alignment != null && s.detectedTargets.isNotEmpty() -> "${alignment.method} · ${alignment.inliers} 點 · 記住 ${alignment.viewCount} 個角度"
                    else -> "移開手，將按鍵和面板外框放入鏡頭"
                }
                Text(label + when {
                    s.guidance.projectedTip!=null -> "  ·  視差補償中"
                    (s.previewFinger ?: s.telemetry.finger).landmarks.size==21 -> "  ·  已偵測到手"
                    else -> ""
                },color=C.MutedLight,fontSize=14.sp)
            }
            val ks = s.kioskSession
            if (ks != null) {
                Text(
                    "多頁 Kiosk：${ks.profileName}（步驟 ${ks.stepIndex}/${ks.totalSteps}） · ${ks.driftState.labelZh}",
                    color = if (ks.driftState == DriftState.DRIFT_FALLBACK_OCR) C.GateYellow else C.ElectricCyan,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            if (s.demo) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    PracticeScenario.entries.forEach { sc ->
                        OutlinedButton(
                            onClick = { viewModel.switchPracticeScenario(sc) },
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)
                        ) {
                            Text(
                                sc.labelZh.replace("3步驟", ""),
                                fontSize = 14.sp,
                                color = if (s.practiceScenario == sc) C.HighContrastYellow else C.PureWhite
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = viewModel::simulateNfcTap, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                        Text("模擬 NFC 秒啟", color = C.ElectricCyan, fontSize = 14.sp)
                    }
                    if (ks != null) {
                        TextButton(onClick = viewModel::toggleDemoPopup, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text(
                                if (ks.popupSimulated) "關閉模擬彈窗" else "模擬促銷彈窗 (Drift)",
                                color = C.GateYellow,
                                fontSize = 14.sp
                            )
                        }
                    }
                }
                Text("模式 ${s.trackingMode.labelZh} · 特徵點 ${s.telemetry.alignment?.inliers ?: 0} · 模擬角度 ${s.tiltState.tiltAngleDeg.toInt()}°",
                    color=C.MutedLight,fontSize=13.sp)
                if (selected != null && !s.isScanningOcr) {
                    if (s.waiting) Action("模擬點按並核對",Modifier.fillMaxWidth(),C.GateGreen, action = viewModel::simulateTap)
                    else Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Action("移到目標",Modifier.weight(1f),C.ElectricCyan) { viewModel.movePractice(selected.center) }
                        Action(if(s.tiltState.tiltAngleDeg>20) "模擬回正" else "模擬傾斜",Modifier.weight(1f)) { viewModel.toggleAngle() }
                    }
                }
            }
            if (!s.waiting && !s.isScanningOcr) AccessibleControlDeck(s,viewModel::selectTarget)
            if (!s.demo && s.isDebugOverlayEnabled && s.detectedTargets.isNotEmpty()) {
                Text("輪廓 ${s.detectedTargets.count { it.outline.isNotEmpty() }} / ${s.detectedTargets.size} 鍵 · 其餘依文字估計位置",color=C.MutedLight,fontSize=14.sp)
            }
            if (!s.demo && s.isDebugOverlayEnabled) DebugTelemetryHud(s,Modifier.fillMaxWidth())
            if (!viewModel.voiceReady) Text("無可用的離線中文語音，請先安裝語音包。",color=C.MutedLight,fontSize=15.sp)
            if (!s.demo) s.modelInitError?.let { Text(it,color=C.GateRed) }
            if (s.detectedTargets.isNotEmpty() && selected == null) TextButton(onClick=viewModel::readKeys) { Text("朗讀全部按鍵") }
            Text("僅供低風險測試。請勿操作付款或加熱設備。",color=C.MutedLight,fontSize=15.sp)
        }
        Row(Modifier.padding(vertical=10.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Action(if(s.demo) "重設練習" else "掃描面板",Modifier.weight(1.3f),C.HighContrastYellow, action = viewModel::scanPanel)
            Action("停止",Modifier.weight(1f),Color(0xFFFFA59A)) { viewModel.stopGuidance() }
        }
    }
}
