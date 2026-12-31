import subprocess,re,time,sys,io,xml.etree.ElementTree as E
from PIL import Image
P='com.cardashboard.app.dev'; relato=[]
def adb(*a,b=False): r=subprocess.run(['adb',*a],capture_output=True,timeout=90); return r.stdout if b else r.stdout.decode(errors='replace')+r.stderr.decode(errors='replace')
def nos():
    for _ in range(5):
        adb('shell','rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml'); x=adb('exec-out','cat','/sdcard/u.xml')
        try: return [(n.get('text') or n.get('content-desc') or '',list(map(int,re.findall(r'\d+',n.get('bounds'))))) for n in E.fromstring(x[x.index('<?xml'):]).iter('node')]
        except Exception: time.sleep(2)
    return []
def tocar(s,qual=0):
    a=[b for t,b in nos() if t.startswith(s)]
    if len(a)<=qual: relato.append(f'NAO ACHEI {s}: '+' | '.join(t for t,_ in nos() if t)[:600]); return
    b=a[qual]; adb('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(2)
def foto(n,larg=430):
    im=Image.open(io.BytesIO(adb('exec-out','screencap','-p',b=True))).convert('RGB'); im=im.resize((larg,im.height*larg//im.width),Image.LANCZOS); im.save(f'.captura/fotos/{n}.webp',quality=42,method=6)
    relato.append(f'{n}: vivo={bool(adb("shell","pidof",P).strip())}')
def tela(w,h,d): adb('shell',f'wm size {w}x{h}'); adb('shell',f'wm density {d}'); time.sleep(3)
def banco(origem):
    adb('shell','am','force-stop',P); adb('push',origem,'/data/local/tmp/c.db'); adb('shell','chmod 644 /data/local/tmp/c.db')
    relato.append(adb('shell',f'run-as {P} sh -c "mkdir -p databases; rm -f databases/consumo.db*; cat /data/local/tmp/c.db > databases/consumo.db; ls -la databases"').strip()[-200:])
def abrir(): adb('shell','am','start','-W','-n',f'{P}/com.cardashboard.app.telas.MainActivity'); time.sleep(4)
subprocess.run(['mkdir','-p','.captura/fotos'])
relato.append(adb('install','-g','app/build/outputs/apk/debug/app-debug.apk').strip()[-60:]); tela(1080,2520,420)
subprocess.run([sys.executable,'.captura/semear.py','c1.db'],check=True); banco('c1.db'); abrir(); adb('shell','am','force-stop',P)
subprocess.run('adb exec-out run-as '+P+' cat databases/consumo.db > c2.db; adb exec-out run-as '+P+' cat databases/consumo.db-wal > c2.db-wal; [ -s c2.db-wal ] || rm -f c2.db-wal',shell=True)
relato.append(subprocess.run([sys.executable,'.captura/semear.py','c2.db','2'],capture_output=True,text=True).stdout+'migrado'); banco('c2.db')
abrir(); tocar('Viagens'); foto('1-viagens')
def rolar(n=1):
    for _ in range(n): adb('shell','input','swipe','540','1900','540','700','400'); time.sleep(1)
rolar(2); antes=[t for t,_ in nos()]; tocar('8:00'); foto('2-antiga',250); adb('shell','input keyevent 4'); time.sleep(2); relato.append(f'volta ao mesmo ponto: {antes==[t for t,_ in nos()]}')
rolar(-1) if False else adb('shell','input','swipe','540','700','540','2300','100'); adb('shell','input','swipe','540','700','540','2300','100'); time.sleep(1); tocar('‹'); foto('3-mes')
tocar('›'); tocar('Tanques'); tocar('Tanque em uso'); rolar(1); foto('4-uso'); tocar('Corrigir ou excluir'); foto('5-corrigir',250); adb('shell','input keyevent 4'); adb('shell','input keyevent 4'); time.sleep(2)
adb('shell','settings put system font_scale 1.3'); time.sleep(3); tocar('Viagens',0); abrir(); foto('6-fonte',300); adb('shell','settings put system font_scale 1.0'); time.sleep(2)
banco('c3.db'); abrir(); tocar('Viagens'); foto('7-inicio-viagens',300); tocar('Tanques'); foto('8-inicio-tanques',300)
banco('c4.db'); abrir(); tocar('Viagens'); foto('9-vazio-viagens',250); tocar('Tanques'); foto('9-vazio-tanques',250)
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:25]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato)); print('\n'.join(relato))
