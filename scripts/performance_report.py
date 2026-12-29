"""Local FormoTouch camera CSV inspection. No dependencies."""
import argparse
import csv
import math
from pathlib import Path
from collections import Counter, defaultdict

def report(path):
    with path.open(encoding="utf-8-sig", newline="") as f:
        rows = list(csv.DictReader(f))
    if not rows or not {"elapsed_ms","hand_ms","backend","first_draw_ms","panel_ms","tilt_deg","method","issue"}.issubset(rows[0]):
        raise ValueError("請選擇指界 1.5 的效能 CSV，並先確認已有相機資料。")
    if any(None in r or any(v is None for v in r.values()) for r in rows):
        raise ValueError("CSV 欄數不一致")
    def times(values):
        series = sorted(float(v) for v in values if v and math.isfinite(float(v)) and float(v)>0)
        if not series:
            return "無有效樣本"
        median, p95 = [series[math.ceil(len(series)*q)-1] for q in (.5,.95)]
        return f"中位數 {median:.1f} ms，P95 {p95:.1f} ms，共 {len(series)} 筆"
    print(f"\n{path.name}　{len(rows)} 幀")
    groups = defaultdict(list)
    angles = defaultdict(list)
    issues = Counter()
    recoveries = []
    lost = None
    for r in rows:
        if r["hand_width_px"] and int(r["hand_width_px"])>0:
            groups[(r["backend"],r["hand_width_px"],r["detected"])].append(r["hand_ms"])
        if not r["method"]:
            if r["analysis_ms"]:
                lost = None
            continue
        ok = r["method"] != "lost"
        deg = float(r["tilt_deg"])
        category = next(name for angle,name in ((15,"0–14°"),(30,"15–29°"),(45,"30–44°"),(math.inf,"45° 以上")) if deg < angle)
        angles[category].append(ok)
        if r["issue"]:
            issues[r["issue"]] += 1
        if not ok and lost is None:
            lost = int(r["elapsed_ms"])
        elif ok and lost is not None:
            recoveries.append(int(r["elapsed_ms"])-lost)
            lost = None
    for (backend,width,seen),samples in sorted(groups.items()):
        state = "有指尖" if seen=="true" else "無指尖"
        print(f"{backend} {width}px {state}　{times(samples)}")
    if not groups:
        print("未取得有效手部推論，請確認裝置模型是否可用。")
    for field,name in (("first_draw_ms","分析開始到繪圖"),("convert_ms","畫面轉正"),("panel_ms","面板處理"),("analysis_ms","整幀處理")):
        print(f"{name}　"+times(r[field] for r in rows))
    for label,bucket in sorted(angles.items()):
        print(f"{label} 定位可用　{sum(bucket)}/{len(bucket)} 幀 ({sum(bucket)/len(bucket):.1%})")
    if recoveries:
        print("定位恢復耗時　"+times(recoveries))
    for reason,n in issues.most_common(6):
        print(f"暫停或中斷　{reason}　{n} 幀")
    print("定位可用率只反映演算法通過檢查的比例。點按準確率須另行記錄。")

if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("csv",nargs="+",type=Path)
    for source in parser.parse_args().csv:
        report(source)
