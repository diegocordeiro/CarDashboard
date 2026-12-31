import io,json,re,sqlite3,subprocess,sys,time,zipfile
src=open('.captura/dirigir.py').read(); exec(src[:src.index("subprocess.run(['mkdir'")])
subprocess.run(['mkdir','-p','.captura/fotos']); PARTE=sys.argv[1]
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

# 1: migração, primeiro uso, registrar e fechamento do app no meio
def v3():
    subprocess.run([sys.executable,'.captura/semear.py','c1.db'],check=True); x=sqlite3.connect('c1.db')
    for c in ('km','litros'): x.execute(f'ALTER TABLE amostra ADD COLUMN {c} REAL')
    x.execute('ALTER TABLE viagem ADD COLUMN semPreco REAL NOT NULL DEFAULT 0'); x.execute('PRAGMA user_version=3'); x.commit()
    e=json.loads(x.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0])
    for k in ('a','b','geral'): e[k]['semPreco']=0
    e['rodado']=e['geral']; x.execute('UPDATE carro SET estado=?',(json.dumps(e),)); x.commit(); a=despejo(x); x.close()
    banco('c1.db'); abrir(); foto('1a-agora',330); time.sleep(1); b=puxar('d1.db'); d=despejo(b)
    diz(f"versao {b.execute('PRAGMA user_version').fetchone()} tabelas {sorted(d)}")
    for t in a: diz(f'{t}: {len(a[t])} linhas, iguais={a[t]==d[t]}')
def primeiro():
    abrir(); aba('Manutenção'); foto('1b-primeiro-uso',330); diz(' | '.join(textos()))
    b=achar('Salvar',exato=True); bater(b); diz('erro sem hodometro: '+' | '.join(textos())[:300]); fechar()
    digitar('No painel do carro','61500'); foto('1c-digitando',330); fechar(); diz('campo: '+' | '.join(textos())[:200])
    bater(achar('Salvar',exato=True)); time.sleep(.5); fechar(); diz('sem intervalo: '+' | '.join(textos())[:400])
    digitar('Distância','10000'); fechar(); digitar('Tempo','12'); fechar(); foto('1d-preenchido',330)
    bater(achar('Salvar',exato=True)); time.sleep(1); foto('1e-comeca-hoje',330); diz(' | '.join(textos()))
def registrar():
    bater(achar('Registrar serviço')); foto('1f-servico-novo',330); diz(' | '.join(textos()))
    bater(achar('Salvar serviço')); diz('vazio: '+' | '.join(textos())[-200:]); bater(achar('OK'))
    bater(achar('Adicionar peça')); foto('1g-peca-nova',330); diz(' | '.join(textos()))
    bater(achar('Óleo do motor')); fechar(); bater(achar('Mais um')); bater(achar('Mais um')); bater(achar('Mais um')); digitar('Preço de cada','54,90'); fechar()
    ir('Acompanhar o desgaste'); digitar('Trocar a cada','10000'); fechar(); foto('1h-peca',330); diz(' | '.join(textos())); bater(achar('Adicionar',exato=True)); time.sleep(1)
    foto('1i-com-peca',330); diz(' | '.join(textos()))
def morrer():
    bater(achar('Adicionar peça')); digitar('Peça','Radiador'); fechar(); foto('1j-antes-de-fechar',250)
    sh('input keyevent 3'); time.sleep(2); sh('am','kill',P); time.sleep(2); diz(f'processo depois de fechar: "{sh("pidof",P)}"'); abrir(); foto('1k-reaberto',330); diz('reaberto: '+' | '.join(textos()))
    fechar(); bater(achar('Adicionar',exato=True)); time.sleep(1); digitar('Mão de obra','220'); fechar(); diz(' | '.join(textos())); bater(achar('Salvar serviço')); time.sleep(2); foto('1l-salvo',330); diz(' | '.join(textos()))
    aba('Serviços'); foto('1m-servicos',330); diz(' | '.join(textos()))
    x=puxar('d2.db'); diz(despejo(x,['plano','hodometro','servico','peca','aviso'])); diz(sh(f'run-as {P} cat shared_prefs/config.xml')[-700:])

# 2: as telas aprovadas, com os mesmos dados dos mockups
def semear(): data('071712002027.00'); limpar(); prova('manutencao'); diz(sh(f'run-as {P} cat files/prova.txt'))
def telas():
    abrir(); aba('Manutenção'); foto('2a-revisao',360); diz(' | '.join(textos())); bater(achar('Óleo do motor')); foto('2b-peca',360); diz(' | '.join(textos())); sh('input keyevent 4'); time.sleep(1.5)
    aba('Serviços'); foto('2c-servicos',360); diz(' | '.join(textos())); aba('Custos'); bater(achar('Maio')); foto('2d-custos',360); diz(' | '.join(textos()))
    bater(achar('Ano',exato=True)); foto('2e-ano',300); diz(' | '.join(textos())); bater(achar('Km rodado',exato=True)); foto('2f-km',300); diz(' | '.join(textos()))
    aba('Revisão'); bater(achar('Registrar serviço')); bater(achar('Copiar da última')); time.sleep(4); foto('2g-registrar',360); diz(' | '.join(textos()))
    bater(achar('Filtro de óleo')); foto('2h-peca-form',360); diz(' | '.join(textos())); sh('input keyevent 4'); time.sleep(1.5); sh('input keyevent 4'); time.sleep(1.5); diz('descartar: '+' | '.join(textos())[-160:]); bater(achar('Descartar',exato=True) or achar('Descartar',1)); time.sleep(1)
def menores():
    bater(achar('68.960') or achar('Hodômetro')); foto('2i-hodometro',300); sh('input keyevent 4'); time.sleep(1.5); fechar()
    bater(achar('Mudar')); foto('2j-plano',300); diz(' | '.join(textos())); sh('input keyevent 4'); time.sleep(1.5)
    bater(achar('Fluido de freio')); foto('2k-fluido',300); diz(' | '.join(textos())); ir('Mudar'); foto('2l-limite',250); diz(' | '.join(textos()))

# 3: avisos, backup e restauração
def avisar():
    diz('rotina '+sh(f'cmd jobscheduler run -f {P} 1')); time.sleep(4); sh('cmd statusbar expand-notifications'); time.sleep(2); foto('3a-aviso',360); diz(' | '.join(textos()))
    x=achar('Ver peças'); 
    if not x: b=achar('Revisão em'); sh('input','swipe',*map(str,(540,(b or [0,600,0,700])[1],540,(b or [0,600,0,700])[1]+500,300))); time.sleep(1); foto('3b-aviso-aberto',300)
    bater(achar('Registrar')); time.sleep(2); foto('3c-do-aviso',250); diz('tocou em registrar: '+' | '.join(textos())[:300]); sh('input keyevent 4'); time.sleep(1)
    diz('de novo '+sh(f'cmd jobscheduler run -f {P} 1')); time.sleep(3); diz('repetiu: '+str(len(re.findall(r'tag=manutencao',sh('dumpsys notification --noredact | grep -o "tag=manutencao[^ ]*"')))))
def guardar():
    abrir(); aba('Ajustes'); ir('Backup no Google Drive'); foto('3d-backup-desligado',330); diz(' | '.join(textos())); bater(achar('Escolher o Google Drive')); time.sleep(3); foto('3e-seletor',250); diz('seletor: '+' | '.join(textos())[:500])
    bater(achar('Save') or achar('Salvar')); time.sleep(5); foto('3f-backup-feito',330); diz(' | '.join(textos()))
    subprocess.run('adb pull /sdcard/Download/CarDashboard-backup.zip b1.zip; adb pull /sdcard/Documents/CarDashboard-backup.zip b1.zip',shell=True); z=zipfile.ZipFile('b1.zip'); diz([(i.filename,i.file_size) for i in z.infolist()]); diz(z.read('resumo.txt').decode()); diz(z.read('ajustes.txt').decode())
    global A; A=despejo(puxar('e1.db'))
def restaurar():
    limpar(); abrir(); foto('3g-app-novo',250); ir('Restaurar backup'); bater(achar('Restaurar um backup')); time.sleep(3); diz('seletor: '+' | '.join(textos())[:400]); bater(achar('CarDashboard-backup')); time.sleep(4); foto('3h-confirmar',300); diz(' | '.join(textos())[-500:])
    bater(achar('Restaurar',exato=True) or achar('RESTAURAR')); time.sleep(5); foto('3i-restaurado',300); diz(' | '.join(textos())[-400:]); bater(achar('OK')); aba('Manutenção'); foto('3j-de-volta',300); bater(achar('Óleo do motor')); ir('Abrir'); time.sleep(3); foto('3k-nota',250); diz('nota aberta em '+sh('dumpsys activity activities | grep -m1 topResumedActivity')[:200]); sh('input keyevent 4')
    B=despejo(puxar('e2.db'))
    for t in A: diz(f'{t}: {len(A[t])} linhas, iguais={A[t]==B[t]}'+('' if A[t]==B[t] else f' {str(A[t])[:300]} != {str(B[t])[:300]}'))
    abrir(); aba('Ajustes'); ir('Backup'); descer(2); foto('3l-depois',300); diz(' | '.join(textos())); ir('Voltar aos dados'); bater(achar('Voltar',exato=True) or achar('VOLTAR')); time.sleep(5); diz('voltou: '+' | '.join(textos())[-300:])
    C=despejo(puxar('e3.db')); diz({t:len(C[t]) for t in C})
def porCima():
    abrir(); aba('Ajustes'); ir('Backup no Google Drive'); bater(achar('Escolher o Google Drive')); time.sleep(3); bater(achar('CarDashboard-backup',1) or achar('CarDashboard-backup')); time.sleep(1); bater(achar('Save') or achar('Salvar')); time.sleep(3); diz('sobrepor: '+' | '.join(textos())[-300:])
    if achar('OK',exato=True): bater(achar('OK',exato=True)); time.sleep(3)
    foto('3m-ja-existe',300); diz('ja existe: '+' | '.join(textos())[-400:])

# 4: nota fiscal, estados e tamanhos de tela
def notas():
    from PIL import ImageDraw
    im=Image.new('RGB',(3000,4000),'white'); ImageDraw.Draw(im).rectangle((400,400,2600,900),fill='navy'); im.save('foto.jpg',quality=90)
    adb('push','foto.jpg','/sdcard/Download/foto.jpg'); open('x.pdf','wb').write(b'%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF'); adb('push','x.pdf','/sdcard/Download/recibo.pdf'); sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/foto.jpg')
    abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('Adicionar peça')); bater(achar('Pneus') or achar('Bateria')); fechar(); foto('4a-ultima-vez',330); diz(' | '.join(textos()))
    ir('Foto ou PDF'); time.sleep(3); foto('4b-seletor',250); diz(' | '.join(textos())[:400]); bater(achar('foto.jpg')); time.sleep(4); foto('4c-com-nota',330); diz(' | '.join(textos()))
    diz(sh(f'run-as {P} ls -la files/notas cache')); bater(achar('Abrir')); time.sleep(3); foto('4d-aberta',200); diz('nota aberta em '+sh('dumpsys activity activities | grep -m1 topResumedActivity')[:200]); sh('input keyevent 4'); time.sleep(2)
def camera():
    [sh('pm','grant','com.android.camera2','android.permission.'+x) for x in ('CAMERA','RECORD_AUDIO','ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION')]
    bater(achar('Remover',exato=True)); bater(achar('Tirar foto')); time.sleep(8); foto('4e-camera',220); diz('camera: '+' | '.join(textos())[:300])
    for q in ('Next','NEXT','Shutter'):
        if achar(q): bater(achar(q)); time.sleep(5)
    diz('depois: '+' | '.join(textos())[:300]); 
    if achar('Done'): bater(achar('Done')); time.sleep(6)
    foto('4f-fotografada',300); diz(' | '.join(textos())); diz(sh(f'run-as {P} ls -la files/notas cache/foto'))
def estados():
    bater(achar('Adicionar',exato=True)); time.sleep(1); sh('input keyevent 4'); time.sleep(1); bater(achar('Descartar',exato=True) or achar('DESCARTAR')); time.sleep(1)
    prova('passou'); abrir(); aba('Manutenção'); foto('4g-passou',330); diz(' | '.join(textos())); prova('emdia'); abrir(); aba('Manutenção'); foto('4h-em-dia',330)
def tamanhos():
    sh('settings put system font_scale 1.3'); time.sleep(3); abrir(); aba('Manutenção'); foto('4i-fonte',330); aba('Custos'); foto('4j-fonte-custos',330); bater(achar('Revisão',exato=True)); bater(achar('Registrar serviço')); foto('4k-fonte-form',330); sh('input keyevent 4'); sh('settings put system font_scale 1.0'); time.sleep(2)
    tela(1968,2184,368); abrir(); aba('Manutenção'); foto('4l-aberto',420); tela(1080,2520,420)

for f in {'1':(v3,primeiro,registrar,morrer),'2':(semear,telas,menores),'3':(semear,avisar,guardar,restaurar,porCima),'4':(semear,notas,camera,estados,tamanhos)}[PARTE]: seguro(f)
relato.append('DIARIO '+sh(f'run-as {P} tail -c 2500 files/diario.txt'))
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:40]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato)); print(relato[-1])
