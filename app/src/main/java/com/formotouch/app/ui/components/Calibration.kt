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
import com.formotouch.app.ui.theme.FormoColors as C
import com.formotouch.app.viewmodel.FormoTouchViewModel
import kotlinx.coroutines.*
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
    fun value(ms:Float?)=ms?.let { "%.1f".format(it) } ?: "—"
    AlertDialog(onDismissRequest={show=false},containerColor=C.SurfaceDark,
        title={ Text("個人校正與測試",color=C.HighContrastYellow) },
        text={ Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text("食指末節長度　$length 毫米",color=C.ElectricCyan,fontSize=17.sp)
            Text("用尺量食指最末端關節的彎折處到指尖。",color=C.PureWhite)
            Slider(value=length.toFloat(),onValueChange={length=it.roundToInt()},valueRange=10f..28f,steps=17,
                modifier=Modifier.semantics { contentDescription="食指末節長度，毫米" })
            Text("指尖懸空上限　$height 毫米",color=C.ElectricCyan,fontSize=17.sp)
            Text("填入靠近時可能離面板最遠的距離。若不確定，保留預設值。低估距離可能使落點偏移。",color=C.PureWhite)
            Slider(value=height.toFloat(),onValueChange={height=it.roundToInt()},valueRange=10f..35f,steps=24,
                modifier=Modifier.semantics { contentDescription="指尖懸空上限，毫米" })
            TextButton(onClick={length=16;height=20}) { Text("恢復預設值",color=C.ElectricCyan) }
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
