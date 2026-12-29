"""Run from repository root with Python, ReportLab, PyMuPDF and Pillow."""
from reportlab.pdfgen import canvas
from reportlab.lib.pagesizes import A4,A3
from reportlab.lib.colors import HexColor
from reportlab.pdfbase import pdfmetrics as pm
from reportlab.pdfbase.ttfonts import TTFont
from pathlib import Path
from math import sin,cos,pi
import fitz
from PIL import Image
import os
F=Path(os.environ.get('WINDIR', 'C:/Windows'))/'Fonts'
for k,f in [('r','msjh.ttc'),('b','msjhbd.ttc'),('n','arialbd.ttf'),('a','arial.ttf')]:
    pm.registerFont(TTFont(k,str(F/f),subfontIndex=0))
K='#0D1D29'; W='#FFFFFF'; P='#F4F6F3'; Y='#FFDA33'; G='#57EAC1'; T='#006955'; D='#405362'; S='#BDD0D5'; R='#FF9986'; L='#CDD7D6'
w,h=A4
left=39
def color(v):return HexColor(v)
def box(x,y,b,d,col,rad=0):
    c.setFillColor(color(col)); c.roundRect(x,h-y-d,b,d,rad,fill=1,stroke=0)
def stroke(x,y,u,v,col=K,d=1):
    c.setStrokeColor(color(col));c.setLineWidth(d);c.line(x,h-y,u,h-v)
def ring(x,y,r,col,d=1,fill=False):
    c.setStrokeColor(color(col));c.setFillColor(color(col));c.setLineWidth(d);c.circle(x,h-y,r,fill=int(fill),stroke=int(not fill))
def tx(x,y,s,size=12,col=K,font='r',maxw=None,align=0):
    if maxw and pm.stringWidth(s,font,size)>maxw:size=maxw/pm.stringWidth(s,font,1)
    wid=pm.stringWidth(s,font,size)
    if x-align*wid<0 or x+(1-align)*wid>w+.5:print('OVERFLOW',s)
    c.setFillColor(color(col));c.setFont(font,size);c.drawString(x-align*wid,h-y,s)
def para(x,y,s,width=514,size=12.5,lead=21,col=D,font='r'):
    for block in s.split('|'):
        line=''
        for ch in block:
            if pm.stringWidth(line+ch,font,size)>width and ch not in '。，、！？）》」；':
                tx(x,y,line,size,col,font);y+=lead;line=''
            line+=ch
        tx(x,y,line,size,col,font);y+=lead
    return y
def brand(x,y,light=False):
    col=Y if light else K
    for r in [5,10]:ring(x+10,y-5,r,col,1.6)
    stroke(x+10,y-5,x+21,y-16,col,2.1)
    tx(x+30,y,'指界  FormoTouch',14,col,'b')
def phone(name,x,y,b):
    d=b*2400/1080
    box(x-3,y-3,b+6,d+6,'#344653',b*.102)
    c.saveState();path=c.beginPath();path.roundRect(x,h-y-d,b,d,b*.085);c.clipPath(path,stroke=0)
    c.drawImage('scripts/evidence/'+name+'.png',x,h-y-d,b,d,mask='auto')
    c.restoreState()
def start(n,cat,title,sub):
    box(0,0,w,h,P);brand(39,46)
    tx(556,45,cat,10,T,'n',align=1)
    stroke(39,65,556,65,K,1)
    tx(39,119,title,28,K,'b',517)
    para(40,151,sub,510,13,21)
    stroke(39,788,556,788,L)
    tx(39,811,'第 24 屆育秀盃創意獎    /    數位應用類',9,D,'b')
    tx(556,811,f'{n:02}    /    10',10,K,'n',align=1)
    c.bookmarkPage('s'+str(n));c.addOutlineEntry(title,'s'+str(n))
def note(y,s):
    tx(39,y,s,9.1,D,'r',516)
def part(y,k,t,s,x=39,b=517):
    stroke(x,y,x+b,y,L)
    tx(x,y+27,k,13,T,'n');tx(x+36,y+27,t,15.5,K,'b',b-36)
    para(x+36,y+52,s,b-40,12.4,20)
def link(x,y,s,url):
    tx(x,y,s,9,T,'b')
    c.linkURL(url,(x,h-y-3,x+pm.stringWidth(s,'b',9),h-y+11),relative=0)
def end():c.showPage()
def target(x,y,scale=1):
    c.saveState();c.translate(x,h-y);c.scale(scale,scale);c.translate(0,-h)
    for j in range(4):
        ring(0,0,43+24*j,['#407677','#305659','#25424A','#203943'][j],1.5)
    for a in range(0,360,10):
        q=a*pi/180;stroke(109*cos(q),109*sin(q),115*cos(q),115*sin(q),G if a%30==0 else '#50737C',1)
    ring(0,0,26,Y,2);ring(0,0,8,Y,fill=True)
    for sig in [-1,1]:
        stroke(34*sig,0,52*sig,0,Y,2);stroke(0,34*sig,0,52*sig,Y,2)
    c.setLineCap(1)
    stroke(120,118,22,22,K,42);stroke(120,118,22,22,G,34)
    stroke(132,82,81,63,G,28);stroke(145,61,103,48,G,26);stroke(133,71,119,109,G,35)
    ring(22,22,8,K,2);ring(67,66,5,K,fill=True);stroke(28,28,66,65,K,2)
    c.restoreState()
def flow(y):
    box(39,y,517,219,K,11)
    tx(57,y+33,'CameraX',16,Y,'n')
    tx(57,y+55,'相機取景',11,W,'b')
    stroke(98,y+67,98,y+156,S);stroke(98,y+80,172,y+80,S);stroke(98,y+156,172,y+156,S)
    for i,(a,b,d) in enumerate([('掃描時','ML Kit 中文辨識','建立候選鍵與參考特徵'),('逐幀','MediaPipe + OpenCV','追蹤指尖與面板位置')]):
        z=y+80+i*76;ring(98,z,4,Y,fill=True);box(167,z-29,181,60,'#213A47',6)
        tx(110,z-8,a,10,S,'b');tx(179,z-4,b,13,G,'b');tx(179,z+16,d,10.6,W)
        stroke(348,z,370,z,G);stroke(370,z,370,y+118,G)
    stroke(370,y+118,396,y+118,G)
    tx(393,y+65,'位置可信嗎？',16,W,'b')
    tx(393,y+98,'通過',12,G,'b');tx(393,y+118,'方向、節奏、震動',11,W)
    tx(393,y+153,'不確定',12,R,'b');tx(393,y+173,'停下來，重新對框',11,W)
def parallax(y):
    box(39,y,517,182,K,11)
    stroke(60,y+145,287,y+145,S,3)
    stroke(102,y+33,167,y+145,Y,2)
    stroke(102,y+33,102,y+145,S)
    stroke(136,y+91,136,y+145,G)
    ring(136,y+91,7,G,fill=True)
    ring(167,y+145,5,Y,fill=True)
    tx(65,y+26,'鏡頭',10,W,'b');tx(149,y+87,'懸空指尖',10,G,'b')
    tx(70,y+117,'高度 h',10,G);tx(118,y+61,'θ',12,Y,'b')
    tx(120,y+165,'偏移 e',10,Y,'b')
    tx(305,y+40,'e ≈ h × tan θ',22,Y,'n')
    tx(305,y+74,'假設懸空 20 mm',13,W,'b')
    for i,(a,b) in enumerate([('15°','5.4 mm'),('30°','11.5 mm')]):
        tx(305,y+105+i*27,a,14,S,'n');tx(391,y+105+i*27,b,15,G,'n')
    tx(305,y+160,'簡化幾何估算，非實測誤差。',10,S)
def outcomes(y):
    for i,(a,b) in enumerate([('狀態吻合','新狀態明確對應目標文字。'),('偵測變化','文字有變，仍須核對面板。'),('無法確認','沒有充分證據，請勿直接重按。'),('操作不符','顯示另一個已知選項，先停止。')]):
        x=39+(i%2)*264;z=y+i//2*71
        stroke(x,z,x+248,z,L)
        tx(x,z+23,a,14,T if i<2 else K,'b');tx(x,z+44,b,11,D)
def cover():
    box(0,0,w,h,K)
    tx(39,49,'FORMOTOUCH     /     OFFLINE TOUCH GUIDANCE',11,G,'n')
    tx(556,49,'數位應用類',11,W,'b',align=1)
    stroke(39,70,556,70,'#46616B')
    tx(35,166,'指界',79,Y,'b')
    tx(209,163,'FormoTouch',43,W,'n')
    tx(40,211,'離線自適應無障礙觸控導引系統',21,W,'b')
    tx(39,285,'「快洗」在哪裡？',26,W,'b')
    tx(39,322,'讓手指聽見方向。',26,G,'b')
    para(41,366,'手機讀出平面按鍵，追蹤食指。|遠處聽方向，靠近時聽節奏。|一旦失去定位，立即暫停。',292,14,25,S)
    target(164,571,1)
    phone('guide',342,262,192)
    tx(342,716,'Android 練習畫面，指尖為模擬輸入。',10.5,S)
    box(0,752,w,90,Y)
    tx(39,790,'裝置端辨識     /     不確定就暫停     /     沿用現有面板',17,K,'b')
    tx(40,819,'第 24 屆育秀盃創意獎        數位應用類初賽企劃書',10.5,K,'b')
    end()
out=Path('output/entry')
tmp=Path('tmp/pdfs');tmp.mkdir(parents=True,exist_ok=True)
c=canvas.Canvas(str(out/'FormoTouch.pdf'),pagesize=A4,pageCompression=1)
c.setTitle('指界 FormoTouch｜離線自適應無障礙觸控導引系統');c.setAuthor('FormoTouch')
cover()
start(2,'01    /    THE NEED','能讀出按鍵，手指還是找不到落點','想把洗衣機切到「快洗」。聽完六個選項後，使用者仍要知道手指在哪裡、該往哪邊移動，以及剛才那一下有沒有生效。')
box(39,200,517,137,K,10)
for x,num,lab,desc in [(60,'54,048','人領有視覺障礙證明','臺灣，2025 年'),(310,'20.06%','人口年滿 65 歲','臺灣，2025 年 12 月底')]:
    tx(x,257,num,37,Y,'n');tx(x,291,lab,15,W,'b');tx(x,316,desc,11,S)
note(361,'兩個群體有重疊，人口數僅說明使用情境，不能相加或直接推估用戶數。')
part(394,'01','接觸前，缺少觸覺線索','平整玻璃上沒有可摸索的按鍵邊界。在觸碰即觸發的介面上，摸索位置的動作本身就可能變成一次選擇。')
part(499,'02','移動時，手與手機都在動','手指靠近按鍵會遮住文字。若手機同時左移，原來的「快洗」座標就會偏離。系統必須持續核對面板位置。')
part(604,'03','接觸後，變化未必代表成功','倒數時間跳動、指示燈微亮，或選到相鄰模式，都可能改變畫面。系統要交代看到了什麼，也要能說出「無法確認」。')
link(39,743,'資料來源  1    衛福部社家署《社區發展季刊》第 194 期，視覺障礙者生活重建與長期照顧服務','https://cdj.sfaa.gov.tw/Journal/Content?gno=13381')
link(39,764,'資料來源  2    內政部，民國 114 年 12 月戶口統計資料分析，第十項','https://www.moi.gov.tw/News_Content.aspx?n=9&s=335870')
end()
start(3,'02    /    LANDSCAPE','從辨識面板到判斷何時該停','既有研究與產品已展示多種導引方式。指界選擇以繁體中文家電為起點，把斷網操作、拒絕放行與事後核對做成可以分別測試的功能。')
for i,(name,tech,body,url) in enumerate([
('VizLens','群眾標註與即時回饋','使用者拍攝介面，再由多人協作標註元件。指界在手機端建立文字候選，可在沒有外部標註人員時開始練習。','https://www.hcii.cmu.edu/project/vizlens'),
('TouchGuide','空間音效與觸覺引導','Devpost 原型用語音、空間聲音與震動引導手指。指界另外記錄相對角度與追蹤品質，讓暫停判斷可重現。','https://devpost.com/software/touch-guide'),
('Warmer','語音指定與連續操作','iPhone 應用支援說出需求，按下後再讀下一頁。指界先限定單鍵任務，當新狀態不明時停止，不自行進入下一步。','https://apps.apple.com/hk/app/warmer-touchscreen-guide/id6845451528')]):
    y=209+i*128;stroke(39,y,556,y,L);tx(39,y+34,name,18,K,'n');link(40,y+62,'查看原始資料',url)
    tx(197,y+32,tech,15,T,'b');para(197,y+57,body,351,12,20)
box(39,604,517,137,K,10)
tx(60,639,'指界的驗證問題',18,Y,'b')
para(60,670,'在相同面板、相同手部輸入下，加入面板追蹤與角度限制後，能否減少錯誤放行？如果暫停太頻繁而使人放棄，保護機制就需要重新調整。',465,13,22,W)
note(765,'比較依各專案公開說明。未公開的功能或效能，不推定為缺少或表現較差。')
end()
start(4,'03    /    USER JOURNEY','一次只完成一個選擇','以「快洗」為例。在相機模式先正對面板並移開手，掃描後選定按鍵。練習模式提供相同的導引判斷，可先熟悉停止與回正的提示。')
for i,(name,lab,desc) in enumerate([('practice','掃描與選鍵','找到快洗'),('guide','移動食指','依方向靠近'),('lock','穩定對準','等待確認音'),('result','核對狀態','檢查新文字')]):
    x=41+i*132;phone(name,x,215,114);tx(x,501,'0'+str(i+1),11,T,'n');tx(x,526,lab,14,K,'b');tx(x,547,desc,11,D)
note(577,'Android 16 模擬器畫面。按鍵位置由練習版面提供，指尖由觸控輸入模擬，文字由裝置端 OCR 讀取。')
part(606,'A','先在模擬環境練習','使用者隨時可按下「停止」。練習面板不連接任何家電，適合在進入真實環境前熟悉操作，亦可作為觀察員教學工具。')
part(696,'B','限制有立即後果的操作','辨識到付款、加熱、取消等風險詞時拒絕導引。文字可能漏辨，測試範圍仍須排除實際交易、醫療及加熱設備。')
end()
start(5,'04    /    SYSTEM DESIGN','掃描一次，持續更新手指與按鍵的位置','慢速辨識在掃描或核對時啟動。即時處理只取最新影格，避免舊畫面排隊，讓按鍵位置能跟著手機移動。')
flow(196)
part(447,'01','建立參考畫面','CameraX 以 720p 為目標取景。ML Kit 在本機辨識中文，以文字框中心作為候選落點，同時保留 ORB 特徵供後續比對。')
part(545,'02','追蹤與投影','MediaPipe 輸出手部關鍵點。排除手部外接區域後，OpenCV 對照原始面板，以 RANSAC 篩選匹配點並估計平面投影。')
part(644,'03','決定回饋與核對時機','Kotlin 狀態機依相對距離、指尖穩定度與角度決定提示。鎖定後停止發出新指令，等待手離開畫面，再做一次文字核對。')
note(762,'初賽採清單選鍵。純圖示模型、語音選鍵及個人家電記憶庫列入下一階段，尚未納入本次驗證。')
end()
start(6,'05    /    UNCERTAINTY','手指懸空時，畫面重疊仍可能按偏','以單眼鏡頭觀察面板，指尖懸空高度與斜拍角度都會影響落點。手機量到的是相對掃描姿態的角度，初始取景仍需正對面板。')
parallax(192)
part(398,'01','移動或遮擋時，重新找面板','每幀都回到原始掃描比對。至少需要 12 個內點、55% 內點比例及足夠的空間分布。反光或遮擋導致證據不足時，隱藏不可靠的框並暫停。')
part(492,'02','移手後，再核對文字','鎖定後連續 450 毫秒未偵測到手，才重新辨識。比較「目前」「狀態」「已選」開頭的文字。沒有相容狀態列時，不宣稱已按對。')
outcomes(607)
note(766,'辨識到的狀態只能作為線索。相機無法證明手指接觸，也無法保證機台已執行動作。')
end()
start(7,'06    /    INTERACTION','越靠近，語音越少，節奏越密','以食指末節兩個關鍵點的像素距離估算比例，假設末節長 1.6 公分。不同手型和彎曲角度會影響估值，因此距離只用於分段提示。')
phone('guide',42,207,188)
for i,(title,desc,num) in enumerate([('遠距   /   超過 8 公分','說出移動方向，避免連續播報。',0),('中距   /   約 3 至 8 公分','短語音搭配慢速提示音與輕震。',4),('近距   /   約 1 至 3 公分','減少語音，提示音加快、震動增強。',9),('鎖定   /   穩停至少 0.4 秒','在容許範圍才發出長音與雙震。',2)]):
    x=263;y=207+110*i;stroke(x,y,555,y,L)
    tx(x,y+24,title,14,T,'b');tx(x,y+48,desc,11.8,D)
    if not num:tx(x,y+78,'「往右」',14,K,'b')
    for j in range(num):
        xx=x+7+j*(35 if num==2 else 250/num);box(xx,y+74-j*.8,22 if num==2 else 8,12+j*1.3,K,3)
box(39,663,517,91,Y,9)
tx(57,692,'能否鎖定，還取決於按鍵大小。',15,K,'b')
para(57,718,'鎖定半徑取估計 1 公分與文字框短邊 42% 的較小值。超過 14° 先暫停，超過 20° 轉紅。畫面同時用文字說明原因。',477,11.5,18,K)
note(775,'左圖為練習畫面。右圖示意回饋節奏，實際語音須有裝置端中文語音包。')
end()
start(8,'07    /    EVIDENCE','飛航模式下，能否辨識並在斜拍時暫停？','以 Android 16 模擬器啟動練習模式，選取快洗，模擬傾斜、回正與點按。此測試涵蓋畫面、離線文字辨識與狀態轉換。')
phone('pause',40,206,144)
for i,(a,b) in enumerate([('6 / 6','單張合成面板的六個鍵名均有讀出。'),('27°','模擬傾斜時隱藏方向箭頭並暫停。'),('18 / 18','單元測試通過，涵蓋座標、閘控與核對。'),('127.8 MB','ARM64 測試包通過簽章驗證，無網路權限。')]):
    y=205+83*i;stroke(209,y,556,y,L);tx(209,y+33,a,23,T,'n');tx(210,y+59,b,12,D)
note(552,'模擬器使用練習版 APK。按鍵框為預設，ORB 以同一張圖比對。以上結果不能推估實機命中率或抗晃能力。')
tx(39,595,'下一步，以相同面板進行四組交叉測試',17,K,'b')
for i,(a,b) in enumerate([('A','無輔助'),('B','文字朗讀'),('C','指尖導引'),('D','加上定位閘控')]):
    x=39+130*i;box(x,611,125,41,K if i==3 else L,5);tx(x+9,637,a,14,Y if i==3 else T,'n');tx(x+31,637,b,11,W if i==3 else K,'b')
para(39,681,'先邀請 3 至 5 人輪換組別順序，每組完成相同任務。記錄首按是否命中、耗時、誤觸與放棄。錯誤放行率以落點在目標外的放行次數除以全部可判讀的放行次數。',514,12.3,20)
note(758,'實機目標：追蹤至少 20 FPS、端到端延遲不超過 150 ms、首按命中率至少 80%。尚無真人試驗結果。'.replace('目標：','目標為'))
end()
start(9,'08    /    SERVICE MODEL','從一台熟悉的洗衣機開始','第一個服務場景是輔具據點的家電操作教學。使用者先用練習面板掌握節奏，再由陪同者協助確認家中設備是否適合使用。')
box(39,202,517,150,K,10)
tx(59,237,'家庭端',16,G,'b');tx(59,268,'免費練習與單鍵導引',17,W,'b');tx(59,303,'使用現有手機與家電。',12,S)
stroke(287,226,287,328,'#56727C')
tx(308,237,'設備與服務端',16,Y,'b');tx(308,268,'按型號建檔與維護',17,W,'b');tx(308,303,'由合作方付費驗收與更新。',12,S)
part(383,'01','合作方提供什麼？','家電業者提供按鍵區域、狀態文字、危險操作及版本資料。團隊建立面板描述檔，與輔具據點共同驗證。介面改版時，舊檔停用並重新驗收。')
part(500,'02','用試辦成本判斷能否持續','假設單一型號建檔及測試需 20 小時，每小時成本 600 元，直接人力為 12,000 元。若試辦報價 20,000 元，餘額 8,000 元仍須支應維護、交通及客服。以上為估算，尚無訂單。')
part(632,'03','驗證效益，也記錄失敗','比較導入前後每次任務需他人介入的次數、維護工時和舊設備可繼續使用的比例。對應 SDG 10 與 11 的包容性目標，不在缺少盤查時推估減碳量。')
note(765,'試辦門檻為合作方能維護版本、使用者能自主停止、觀察員能還原每一次錯誤放行。')
end()
start(10,'09    /    ROADMAP','先驗證停止條件，再擴大使用場域','進度以可重現的證據驗收。只要看見誤導、無法停止或錯誤確認，就保留失敗案例，修正後再擴大測試。')
for i,(date,a,b) in enumerate([('2026 / 12','初賽原型','完成 Android 建置、離線練習與狀態測試。下一步以實機核對取景、震動、語音與面板漂移。'),('2027 / 02','複賽驗證','規劃加入本機家電記憶庫、離線語音選鍵與圖示模型。以未見過的型號驗收，製作一分鐘實機影片。'),('2027 / 04','決賽展示','預計擴大至 15 人，邀請視障者參與並取得同意。準備現場操作、五分鐘簡報與失敗案例分析。')]):
    y=215+106*i;stroke(39,y,556,y,L);tx(39,y+30,date,13,T,'n');tx(39,y+56,a,15,K,'b');para(183,y+30,b,366,12.5,21)
box(39,540,517,147,K,10)
tx(58,572,'職責與交付',17,Y,'b')
for i,(a,b) in enumerate([('行動工程','相機與模型整合、效能量測、版本封裝'),('互動與研究','操作腳本、無障礙檢查、真人試驗與錯誤分析'),('服務與企劃','場域協調、合作成本、圖文及展示流程')]):
    tx(58,602+i*29,a,12,G,'b');tx(165,602+i*29,b,12,W)
para(39,719,'初賽版不儲存相機原圖，不要求登入。未來若開放家電建檔，須讓使用者主動選擇儲存及刪除。實際付款、加熱與醫療操作持續排除。',517,12,20)
note(765,'原型使用 CameraX、ML Kit、MediaPipe 與 OpenCV。企劃以功能與測試紀錄為依據，不主張專利或獲獎背書。')
end();c.save()
def sheet(file,sub,title,dark=False):
    global c
    c=canvas.Canvas(str(tmp/(file+'.pdf')),pagesize=A3)
    c.scale(A3[0]/w,A3[1]/h)
    box(0,0,w,h,K if dark else P)
    brand(39,51,dark)
    tx(556,49,sub,10,G if dark else T,'n',align=1)
    stroke(39,70,556,70,'#4D6572' if dark else L)
    tx(37,126,title,31,Y if dark else K,'b',520)
def finish(file):
    c.showPage();c.save()
    pdf=fitz.open(tmp/(file+'.pdf'))
    pix=pdf[0].get_pixmap(matrix=fitz.Matrix(3508/A3[0],4961/A3[1]),alpha=False)
    im=Image.frombytes('RGB',(pix.width,pix.height),pix.samples).crop((0,0,3508,4961))
    jpg=out/(file+'.jpg')
    im.save(jpg,quality=94,dpi=(300,300),optimize=True,subsampling=0)
    assert jpg.stat().st_size<5000000
    im.thumbnail((480,680));im.save(tmp/(file+'.png'))
sheet('Poster','OFFLINE TOUCH GUIDANCE','讓手指聽見方向。',True)
tx(39,168,'Hear your way to the right key.',23,W,'n')
tx(40,209,'離線自適應無障礙觸控導引系統',15,G,'b')
phone('guide',335,208,202)
target(151,367,.88)
para(39,540,'在平滑的洗衣機面板前，|手機讀出按鍵，追蹤食指。|遠處聽方向，近處聽節奏。|定位不穩，提示就停下。',283,17,29,W,'b')
para(40,666,'Chinese labels are read on the phone.|Tones and vibration guide your finger.|Guidance pauses if tracking falters.',286,12,18,S,'a')
tx(335,682,'Android 練習模式，指尖為模擬輸入。',10,S)
box(0,745,w,97,Y)
tx(39,783,'選擇目標       移動食指       穩定對準       核對狀態',18,K,'b')
tx(40,812,'SELECT                  MOVE                     ALIGN                     CHECK',11,K,'n')
finish('Poster')
sheet('01-Interface','01    /    INTERACTION','同一個目標，兩種導引狀態')
tx(39,158,'快洗鍵在右上方。當相對角度過大，方向提示隨即停止。',14,D)
for i,(n,a,b) in enumerate([('guide','01    正常導引','指尖在左下方，箭頭指向目標。'),('pause','02    傾角過大','模擬傾斜 27°，回正前不放行。')]):
    x=57+265*i;phone(n,x,197,212);tx(x,710,a,18,T if i==0 else '#A02C22','b');tx(x,739,b,12,D)
stroke(39,769,556,769,L)
tx(39,795,'Android 16 模擬器練習畫面。按鍵布局、指尖與角度為模擬資料。',11,D)
tx(39,815,'Emulator demonstration with simulated fingertip and tilt.',10,T,'n')
finish('01-Interface')
sheet('02-System','02    /    SYSTEM DESIGN','如何決定何時暫停？')
tx(39,155,'把面板定位和指尖追蹤分開檢查，再決定是否提示。',13,D)
flow(178);parallax(413)
tx(39,630,'移手後，依據狀態文字回報結果',17,K,'b')
outcomes(652)
tx(39,810,'Offline processing    /    Geometric estimate    /    Four possible outcomes',10,T,'n')
finish('02-System')
