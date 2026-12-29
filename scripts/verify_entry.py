from pathlib import Path
from PIL import Image
from zipfile import ZipFile,ZIP_DEFLATED
import fitz,hashlib,os,xml.etree.ElementTree as ET
out=Path('output')
entry=out/'entry'
files=sorted(entry.glob('*'))
assert len(files)==5
pdf=fitz.open(entry/'FormoTouch.pdf')
assert len(pdf)==10
body=''.join(p.get_text() for p in pdf)
assert '指界' in body and '18 / 18' in body and '≈' in body
summary=(entry/'FormoTouch.txt').read_text('utf8')
assert len(summary)<500
extra=[m.strip() for m in os.environ.get('FORMOTOUCH_FORBIDDEN_MARKERS','').split(',') if m.strip()]
for marker in ['指導老師','@gmail','大學','科大','學系','教授','\ufffd',*extra]:
    assert marker not in body+str(pdf.metadata)+summary,marker
print(len(pdf),'pages',len(summary),'characters')
for jpg in entry.glob('*.jpg'):
    im=Image.open(jpg)
    print(jpg.name,im.size,im.info['dpi'],jpg.stat().st_size)
    assert im.format=='JPEG' and im.info['dpi']==(300,300) and im.size==(3508,4961) and jpg.stat().st_size<5000000
    im.verify()
tests=[ET.parse(f).getroot() for f in Path('app/build/test-results/testDebugUnitTest').glob('TEST-*.xml')]
counts={key:sum(int(s.attrib[key]) for s in tests) for key in ('tests','failures','errors','skipped')}
assert counts==dict(tests=29,failures=0,errors=0,skipped=0)
print(counts)
for apk in (out/'app').glob('*.apk'):
    assert apk.stat().st_size<200000000
    with ZipFile(apk) as z:
        assert not z.testzip()
        assert 'assets/hand_landmarker.task' in z.namelist()
        for lib in ['libmediapipe_tasks_vision_jni','libopencv_java4','libmlkit_google_ocr_pipeline']:
            assert 'lib/arm64-v8a/'+lib+'.so' in z.namelist()
    print(apk.name,apk.stat().st_size)
package=out/'FormoTouch-Entry.zip'
with ZipFile(package,'w',ZIP_DEFLATED) as z:
    for f in files:z.write(f,f.name)
with ZipFile(package) as z:
    assert z.testzip()==None
    for f in files:assert z.read(f.name)==f.read_bytes()
(out/'SHA256.txt').write_text(''.join(hashlib.sha256(f.read_bytes()).hexdigest()+'  '+f.relative_to(out).as_posix()+'\n' for f in [*files,package,*sorted((out/'app').glob('*.apk'))]),'utf8')
print('PASS')
