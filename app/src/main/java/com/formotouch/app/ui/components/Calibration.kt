package com.formotouch.app.ui.components

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.formotouch.app.model.KioskPriorRegistry
import com.formotouch.app.ui.theme.FormoColors as C
import com.formotouch.app.viewmodel.FormoTouchViewModel
import kotlinx.coroutines.*
import java.util.Locale
import kotlin.math.roundToInt

@Composable fun CalibrationControl(vm:FormoTouchViewModel,enabled:Boolean) {
    var show by remember { mutableStateOf(false) }
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    val log=vm.dualTrackAnalyzer.performance
    val picker=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if(uri!=null) scope.launch {
            val success=withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).bufferedWriter(Charsets.UTF_8).use {
                        it.write("\uFEFF")
                        it.write(log.csv())
                    }
                }.isSuccess
            }
            Toast.makeText(ctx,if(success) "已匯出效能紀錄" else "寫入失敗，請另選位置",Toast.LENGTH_LONG).show()
        }
    }
    val jsonExporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).bufferedWriter(Charsets.UTF_8).use {
                        it.write(vm.exportPriorJson())
                    }
                }.isSuccess
            }
            Toast.makeText(ctx, if (ok) "已匯出機台先驗 JSON" else "匯出失敗", Toast.LENGTH_LONG).show()
        }
    }
    val jsonImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val msg = withContext(Dispatchers.IO) {
                runCatching {
                    val stream = requireNotNull(ctx.contentResolver.openInputStream(uri))
                    val raw = stream.use { input ->
                        val maxBytes = KioskPriorRegistry.MAX_JSON_CHARS * 4
                        val buf = java.io.ByteArrayOutputStream()
                        val chunk = ByteArray(4096)
                        while (true) {
                            val read = input.read(chunk)
                            if (read < 0) break
                            require(buf.size() + read <= maxBytes) { "檔案超過大小上限" }
                            buf.write(chunk, 0, read)
                        }
                        buf.toString(Charsets.UTF_8.name())
                    }
                    vm.importPriorJson(raw)
                }.getOrElse { err -> "匯入失敗：${err.message ?: "JSON 格式錯誤"}" }
            }
            Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
        }
    }
    TextButton(enabled=enabled,onClick={show=true}) {
        Text("校正與測試",color=if(enabled) C.ElectricCyan else C.MutedLight,fontSize=15.sp)
    }
    if(!show) return
    var length by remember { mutableIntStateOf(vm.phalanxMm) }
    var height by remember { mutableIntStateOf(vm.hoverMm) }
    var report by remember { mutableStateOf(log.report()) }
    LaunchedEffect(log) {
        while(isActive) {
            delay(1200)
            report=withContext(Dispatchers.Default) { log.report() }
        }
    }
    fun value(ms:Float?)=ms?.let { String.format(Locale.US, "%.1f", it) } ?: "—"
    AlertDialog(onDismissRequest={show=false},containerColor=C.SurfaceDark,
        title={ Text("個人校正與測試 (v2.0)",color=C.HighContrastYellow) },
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("食指末節長度　$length 毫米",color=C.ElectricCyan,fontSize=17.sp)
            Text("用尺量食指最末端關節的彎折處到指尖。",color=C.PureWhite)
            Slider(value=length.toFloat(),onValueChange={length=it.roundToInt()},valueRange=10f..28f,steps=17,
                modifier=Modifier.semantics { contentDescription="食指末節長度，毫米" })
            Text("指尖安全懸空上限　$height 毫米",color=C.ElectricCyan,fontSize=17.sp)
            Text("支援 30–50 mm 高空完成 XY 對準後再垂直輕點（或先靠非觸控邊框作物理支點），大幅減少電容屏誤觸。",color=C.PureWhite)
            Slider(value=height.toFloat(),onValueChange={height=it.roundToInt()},valueRange=10f..50f,steps=39,
                modifier=Modifier.semantics { contentDescription="指尖懸空上限，毫米" })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick={length=16;height=40}) { Text("3–5cm 高空(40mm)",color=C.HighContrastYellow) }
                TextButton(onClick={length=16;height=20}) { Text("標準(20mm)",color=C.ElectricCyan) }
            }
            HorizontalDivider()
            Text("機台語意先驗記憶庫（免雲端後台）",color=C.HighContrastYellow,fontSize=17.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick={ jsonExporter.launch("FormoTouch-kiosk-prior.json") }) { Text("匯出先驗 JSON") }
                OutlinedButton(onClick={ jsonImporter.launch(arrayOf("application/json", "text/*")) }) { Text("匯入 JSON", color=C.ElectricCyan) }
            }
            HorizontalDivider()
            Text("本次相機測試　${report.count} 幀",color=C.HighContrastYellow,fontSize=17.sp)
            Text("手部推論中位數 ${value(report.handMedian)} ms\n手部推論 P95  ${value(report.handP95)} ms\n分析到繪圖 P95  ${value(report.drawP95)} ms\n定位成功 ${report.tracked} / ${report.attempts} 幀\n重新找回 ${report.recoveries} 次",color=C.PureWhite)
            Text("P95 表示 95% 的樣本在此時間內完成。自動保留最近 5,400 幀於記憶體，CSV 不含相片、文字辨識內容及手指座標。",color=C.MutedLight)
            Button(enabled=report.count>0,onClick={show=false;picker.launch("FormoTouch-"+System.currentTimeMillis()+".csv")}) {
                Text("匯出效能 CSV")
            }
            TextButton(onClick={log.clear();report=log.report()}) { Text("清空本次紀錄",color=C.ElectricCyan) }
        } },
        confirmButton={TextButton(onClick={vm.calibrate(length,height);show=false}) { Text("儲存校正",color=C.HighContrastYellow) }},
        dismissButton={TextButton(onClick={show=false}) { Text("關閉",color=C.PureWhite) }})
}
