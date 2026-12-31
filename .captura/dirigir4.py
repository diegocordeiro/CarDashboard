import io,json,re,sqlite3,subprocess,sys,time,zipfile
src=open('.captura/dirigir.py').read(); exec(src[:src.index("subprocess.run(['mkdir'")])
subprocess.run(['mkdir','-p','.captura/fotos']); PARTE=sys.argv[1]
def foto(n,larg=720):
    im=Image.open(io.BytesIO(adb('exec-out','screencap','-p',b=True))).convert('RGB'); im=im.resize((larg,im.height*larg//im.width),Image.LANCZOS); im.save(f'.captura/fotos/{n}.webp',quality=78,method=6)
    relato.append(f'{n}: vivo={bool(adb("shell","pidof",P).strip())}')
def sh(*a): return adb('shell',*a).replace('\r','').strip()
def textos(): return [t for t,_ in nos() if t]
def diz(s): relato.append(str(s)); print(s,flush=True)
def bater(b): sh('input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(1.5)
def achar(s,qual=0,exato=False):
    a=[b for t,b in nos() if (t==s if exato else t.lower().startswith(s.lower()))]
    return a[qual] if len(a)>qual else None
def teclado(): return 'mInputShown=true' in sh('dumpsys input_method | grep mInputShown')
def fechar():
    if teclado(): sh('input keyevent 4'); time.sleep(1)
def digitar(rotulo,valor,qual=0,apagar=12):
    b=achar(rotulo,qual)
    if not b: diz(f'NAO ACHEI CAMPO {rotulo}'); return
    sh('input','tap',str(b[0]+90),str(b[3]+94)); time.sleep(1); sh('input keyevent 123'); sh('input keyevent '+'67 '*apagar); sh('input','text',valor); time.sleep(.7)
def descer(n=1,de=1700,ate=700):
    for _ in range(n): sh(f'input swipe 540 {de} 540 {ate} 300'); time.sleep(.8)
def subir(n=2):
    for _ in range(n): sh('input swipe 540 700 540 1900 120'); time.sleep(.6)
def procurar(s,passos=5,exato=False):
    for _ in range(passos):
        b=achar(s,exato=exato)
        if b and b[3]-b[1]>20: return b
        descer(1,1600,900)
    diz(f'NAO ACHEI {s}: '+' | '.join(textos())[:500])
def ir(s,exato=False):
    b=procurar(s,exato=exato)
    if b: bater(b)
def aba(n): bater(achar(n,exato=True) or achar(n))
def seguro(f):
    try: diz(f'--- {f.__name__}'); f()
    except Exception as e: diz(f'ERRO {f.__name__}: {e!r} | '+' | '.join(textos())[:500])
def prova(o,p=''): sh('am','force-stop',P); time.sleep(1); sh(f'am start -W -n {P}/com.cardashboard.app.ProvaActivity --es o {o} --es p "{p}"'); time.sleep(4)
def puxar(n):
    sh('am','force-stop',P); time.sleep(1)
    subprocess.run(f'rm -f {n}*; for s in "" -wal; do adb exec-out run-as {P} cat databases/consumo.db$s > {n}$s; done; [ -s {n}-wal ] || rm -f {n}-wal',shell=True); return sqlite3.connect(n)
def despejo(x,tabelas=None):
    ts=tabelas or sorted(t for t, in x.execute("SELECT name FROM sqlite_master WHERE type='table' AND name NOT IN('android_metadata','sqlite_sequence')"))
    return {t:x.execute(f'SELECT * FROM {t}').fetchall() for t in ts}
def data(d): adb('root'); time.sleep(3); adb('wait-for-device'); sh('settings put global auto_time 0'); sh(f'date {d}'); time.sleep(1); diz('data '+sh('date'))
def limpar(): sh('pm','clear',P); [sh('pm','grant',P,'android.permission.'+x) for x in ('POST_NOTIFICATIONS','BLUETOOTH_CONNECT')]
relato.append(adb('install','-g','app/build/outputs/apk/debug/app-debug.apk').strip()[-20:]); tela(1080,2520,420); sh('settings put secure show_ime_with_hard_keyboard 1')


def semear(): data('071712002027.00'); limpar(); prova('manutencao'); diz(sh(f'run-as {P} cat files/prova.txt'))
def tabelas(n,*t): diz(despejo(puxar(n),list(t)))
def pasta(nome='Downloads'):
    """No seletor de arquivos, abre a pasta Downloads pelo menu."""
    if not achar('Files in '+nome): bater(achar('Show roots')); time.sleep(1); bater(achar(nome,exato=True)); time.sleep(2)
def confirmar(*s):
    for x in s:
        b=achar(x,exato=True) or achar(x.upper(),exato=True)
        if b: bater(b); time.sleep(1.5); return
    diz(f'NAO ACHEI BOTAO {s}: '+' | '.join(textos())[:300])


def p1(): abrir(); aba('Manutenção'); foto('1-revisao'); bater(achar('Óleo do motor')); foto('2-peca')
def p2(): abrir(); aba('Manutenção'); aba('Serviços'); foto('3-servicos'); aba('Custos'); bater(achar('Maio')); foto('4-custos')
def p3():
    abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('Copiar da última')); time.sleep(5); foto('5-registrar'); bater(achar('Óleo do motor')); foto('6-peca-form')
def p4():
    diz(sh(f'cmd jobscheduler run -f {P} 1')); time.sleep(4); sh('cmd statusbar expand-notifications'); time.sleep(2); foto('7-aviso'); sh('cmd statusbar collapse'); limpar(); abrir(); aba('Ajustes'); ir('Backup no Google Drive'); foto('8-backup')
for f in {'1':(semear,p1),'2':(semear,p2),'3':(semear,p3),'4':(semear,p4)}[PARTE]: seguro(f)
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:40]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato)); print(relato[-1])
