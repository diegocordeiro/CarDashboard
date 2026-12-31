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
    try: diz(f'--- {f.__name__}'); sh('cmd statusbar collapse'); f()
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

# 1: corrigir, excluir, mudar limite, passar do limite
def corrigir():
    abrir(); aba('Manutenção'); aba('Serviços'); foto('1a-servicos',240); bater(achar('14/11')); foto('1b-corrigir',330); diz(' | '.join(textos()))
    digitar('Mão de obra','300,50'); fechar(); diz('total: '+' | '.join(textos())[-60:]); bater(achar('Fluido de freio')); diz(' | '.join(textos())); ir('Remover do serviço'); time.sleep(1); foto('1c-sem-fluido',250); bater(achar('Salvar correção')); time.sleep(1.5); diz('depois: '+' | '.join(textos())[:900])
    bater(achar('17/01')); ir('Excluir serviço'); diz('excluir: '+' | '.join(textos())[-250:]); confirmar('Excluir'); time.sleep(1); diz('sem palhetas: '+' | '.join(textos())[:500]); aba('Revisão'); descer(1); foto('1d-revisao',300); diz(' | '.join(textos()))
    x=puxar('a1.db'); diz(x.execute('SELECT * FROM servico').fetchall()); diz(x.execute('SELECT servico,nome,nota,acompanhar,limiteKm,limiteMeses FROM peca').fetchall()); diz(x.execute('SELECT * FROM hodometro').fetchall())
def limite():
    abrir(); aba('Manutenção'); ir('Bateria'); foto('1e-bateria',250); diz(' | '.join(textos())); ir('Mudar'); digitar('Trocar a cada','2000'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1); foto('1f-bateria-passou',330); diz(' | '.join(textos()))
    sh('input keyevent 4'); time.sleep(1); subir(); foto('1g-lista',300); diz(sh(f'cmd jobscheduler run -f {P} 1')); time.sleep(3); sh('cmd statusbar expand-notifications'); time.sleep(2); diz('aviso: '+' | '.join(textos())[180:600]); sh('cmd statusbar collapse'); time.sleep(1)
def hodometro():
    abrir(); aba('Manutenção'); bater(achar('Hodômetro:')); digitar('No painel do carro','86960'); fechar(); bater(achar('Salvar',exato=True)); diz('typo: '+' | '.join(textos())[-250:]); confirmar('Corrigir'); digitar('No painel do carro','70070'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1.5); foto('1h-passou',330); diz(' | '.join(textos()))
    bater(achar('Mudar')); digitar('Distância','15000'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1.5); diz('plano de 15 mil: '+' | '.join(textos())[:500]); tabelas('a2.db','hodometro','plano','aviso')
    abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('Copiar da última')); time.sleep(4); foto('1i-copiado',330); bater(achar('Salvar serviço')); time.sleep(2); foto('1j-revisao-nova',300); diz(' | '.join(textos())); tabelas('a3.db','hodometro','servico')

# 2: primeiro uso com a última revisão, letra grande, Fold aberto e sensores
def primeiro():
    limpar(); abrir(); aba('Manutenção'); digitar('No painel do carro','61500'); fechar(); digitar('Distância','10000'); fechar(); digitar('Tempo','12'); fechar(); bater(achar('Data: ') or achar('Escolher')); time.sleep(1.5); foto('2a-calendario',160); diz('calendario: '+' | '.join(textos())[:200])
    bater(achar('Previous month') or achar('Mês anterior')); time.sleep(1); x=[b for t,b in nos() if t in('14','14 November 2026') or t.startswith('14 ')]; bater(x[0]); confirmar('OK'); diz('data: '+' | '.join(textos())[-250:])
    bater(achar('Salvar',exato=True)); diz('falta km: '+' | '.join(textos())[-250:]); b=achar('Hodômetro',1); fechar(); digitar('Hodômetro','59950',1); fechar(); foto('2b-ultima',300); bater(achar('Salvar',exato=True)); time.sleep(1.5); foto('2c-pronto',300); diz(' | '.join(textos())); aba('Serviços'); foto('2d-completar',250); diz(' | '.join(textos())); tabelas('b1.db','plano','hodometro','servico')
def grande():
    data('071712002027.00'); limpar(); prova('manutencao'); sh('input keyevent 3'); sh('am','force-stop',P); sh('settings put system font_scale 1.3'); time.sleep(3); abrir(); aba('Manutenção'); foto('2e-letra',260); bater(achar('Óleo do motor')); foto('2f-letra-peca',260); sh('input keyevent 4'); time.sleep(1); aba('Serviços'); foto('2g-letra-servicos',260); aba('Custos'); bater(achar('Ano',exato=True)); foto('2h-letra-custos',260)
    aba('Revisão'); bater(achar('Registrar serviço')); bater(achar('Copiar da última')); time.sleep(4); foto('2i-letra-form',260); bater(achar('Óleo do motor')); foto('2j-letra-peca',260); sh('settings put system font_scale 1.0'); time.sleep(2)
def fold(): sh('am','force-stop',P); tela(1968,2184,368); abrir(); aba('Manutenção'); foto('2k-aberto',360); aba('Custos'); foto('2l-aberto-custos',360); tela(1080,2520,420)

# 3: backup e restauração
def guardar():
    global A
    abrir(); aba('Ajustes'); ir('Backup no Google Drive'); bater(achar('Escolher o Google Drive')); time.sleep(3); pasta(); confirmar('Save'); time.sleep(5); foto('3a-feito',300); diz(' | '.join(textos()))
    subprocess.run('adb pull /sdcard/Download/CarDashboard-backup.zip b1.zip',shell=True); A=despejo(puxar('e1.db'))
def ruim():
    b=open('b1.zip','rb').read(); open('cortado.zip','wb').write(b[:len(b)//2]); adb('push','cortado.zip','/sdcard/Download/cortado.zip'); limpar(); abrir(); foto('3b-app-novo',250); ir('Restaurar backup'); bater(achar('Restaurar um backup')); time.sleep(3); pasta(); diz('seletor: '+' | '.join(textos())[:400]); bater(achar('cortado.zip')); time.sleep(4); foto('3c-ruim',300); diz(' | '.join(textos())[-300:]); confirmar('OK')
def restaurar():
    bater(achar('Restaurar um backup')); time.sleep(3); pasta(); bater(achar('CarDashboard-backup')); time.sleep(4); diz(' | '.join(textos())[-400:]); confirmar('Restaurar'); time.sleep(5); diz(' | '.join(textos())[-300:]); confirmar('OK')
    B=despejo(puxar('e2.db'))
    for t in A: diz(f'{t}: {len(A[t])} linhas, iguais={A[t]==B[t]}'+('' if A[t]==B[t] else f' {str(A[t])[:300]} != {str(B[t])[:300]}'))
def voltar():
    abrir(); aba('Ajustes'); ir('Neste celular'); descer(2); foto('3d-voltar',300); diz(' | '.join(textos())); ir('Voltar aos dados'); diz('voltar: '+' | '.join(textos())[-300:]); confirmar('Voltar'); time.sleep(5); foto('3e-voltou',250); diz('voltou: '+' | '.join(textos())[-300:]); confirmar('OK')
    C=despejo(puxar('e3.db')); diz({t:len(C[t]) for t in C}); diz(sh(f'run-as {P} cat shared_prefs/config.xml')); diz(sh(f'run-as {P} ls -la files files/notas cache'))
def porCima():
    abrir(); aba('Ajustes'); ir('Backup no Google Drive'); bater(achar('Escolher o Google Drive')); time.sleep(3); pasta(); x=[b for t,b in nos() if t=='CarDashboard-backup.zip']; bater(x[0]); time.sleep(1); confirmar('Save'); time.sleep(2); diz('sobrepor: '+' | '.join(textos())[-200:])
    if achar('OK',exato=True): confirmar('OK'); time.sleep(3)
    foto('3f-ja-existe',300); diz('ja existe: '+' | '.join(textos())[-400:]); confirmar('Cancelar'); subprocess.run('adb pull /sdcard/Download/CarDashboard-backup.zip b2.zip',shell=True); diz(f"arquivo intacto: {open('b1.zip','rb').read()==open('b2.zip','rb').read()}")
def fechado():
    """O Android fecha o app com o seletor na frente; ao voltar, a tela de backup reabre e recebe o arquivo."""
    bater(achar('Restaurar um backup')); time.sleep(3); sh('am','kill',P); diz('processo: "'+sh('pidof',P)+'"'); pasta(); bater(achar('CarDashboard-backup')); time.sleep(5); foto('3g-depois-de-fechado',250); diz(' | '.join(textos())[-300:]); confirmar('Restaurar'); time.sleep(5); diz(' | '.join(textos())[-200:]); confirmar('OK'); prova('fim'); diz(sh(f'run-as {P} tail -n 6 files/diario.txt'))

def interrompida():
    """O app caiu depois de conferir e antes de trocar o banco: a próxima abertura termina a troca."""
    sh('am','force-stop',P); x=puxar('f1.db'); x.close(); y=sqlite3.connect('f2.db'); sqlite3.connect('f1.db').backup(y); y.execute("UPDATE carro SET nome='Trocado'"); y.commit(); y.close()
    adb('push','f2.db','/data/local/tmp/n.db'); open('p.json','w').write('{"ajustes":{"etanolComum":"i27","carroAtivo":"l1"},"destino":"","feito":0,"bytes":0}'); adb('push','p.json','/data/local/tmp/p.json'); sh('chmod 644 /data/local/tmp/n.db /data/local/tmp/p.json')
    sh(f'run-as {P} sh -c "mkdir -p files/restauracao; cat /data/local/tmp/n.db > files/restauracao/consumo.db; cat /data/local/tmp/p.json > files/restauracao/pronto.json; echo lixo > databases/consumo.db-wal; echo copia > files/antes-da-restauracao.zip.novo"')
    abrir(); aba('Agora'); diz('trocado: '+' | '.join(textos())[:60]); diz(sh(f'run-as {P} grep etanol shared_prefs/config.xml')); diz(sh(f'run-as {P} ls files databases')); diz(despejo(puxar('f3.db'),['carro'])['carro'][0][:3])

# 4: nota fiscal, câmera e situações
def notas():
    from PIL import ImageDraw
    im=Image.new('RGB',(3000,4000),'white'); ImageDraw.Draw(im).rectangle((400,400,2600,900),fill='navy'); ex=im.getexif(); ex[0x0112]=6; im.save('foto.jpg',quality=90,exif=ex)
    adb('push','foto.jpg','/sdcard/Download/foto.jpg'); open('x.pdf','wb').write(b'%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF'); adb('push','x.pdf','/sdcard/Download/recibo.pdf'); open('y.jpg','w').write('nao sou foto'); adb('push','y.jpg','/sdcard/Download/falsa.jpg')
    abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('Adicionar peça')); bater(achar('Pneus') or achar('Bateria')); fechar()
    ir('Foto ou PDF'); time.sleep(3); pasta(); foto('4a-seletor',250); diz(' | '.join(textos())[:400]); bater(achar('foto.jpg')); time.sleep(4); foto('4b-com-nota',330); diz(' | '.join(textos()))
    diz(sh(f'run-as {P} ls -la files/notas cache')); bater(achar('Abrir')); time.sleep(4); foto('4c-aberta',220); diz('nota aberta em '+sh('dumpsys activity activities | grep -m1 topResumedActivity')[:200]); sh('input keyevent 4'); time.sleep(2)
    bater(achar('Remover',exato=True)); bater(achar('Foto ou PDF')); time.sleep(3); pasta(); bater(achar('falsa.jpg')); time.sleep(3); diz('falsa: '+' | '.join(textos())[-300:]); confirmar('OK'); bater(achar('Foto ou PDF')); time.sleep(3); pasta(); bater(achar('recibo.pdf')); time.sleep(3); diz('pdf: '+' | '.join(textos())[-400:])
def camera():
    [sh('pm','grant','com.android.camera2','android.permission.'+x) for x in ('CAMERA','RECORD_AUDIO','ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION')]
    bater(achar('Remover',exato=True)); bater(achar('Tirar foto')); time.sleep(8); foto('4d-camera',220); diz('camera: '+' | '.join(textos())[:300])
    for q in ('Next','NEXT','Shutter'):
        if achar(q): bater(achar(q)); time.sleep(5)
    diz('depois: '+' | '.join(textos())[:300])
    if achar('Done'): bater(achar('Done')); time.sleep(6)
    foto('4e-fotografada',300); diz(' | '.join(textos())); diz(sh(f'run-as {P} ls -la files/notas cache/foto'))
def compartilhada():
    bater(achar('Adicionar',exato=True)); time.sleep(1); bater(achar('Adicionar peça')); time.sleep(1); foto('4f-segunda-peca',300); diz('segunda peca: '+' | '.join(textos())); digitar('Peça','Parafuso'); fechar(); bater(achar('Adicionar',exato=True)); time.sleep(1); foto('4g-duas-com-nota',300); diz(' | '.join(textos())); sh('input keyevent 4'); time.sleep(1); confirmar('Descartar'); time.sleep(1); diz('descartado: '+' | '.join(textos())[:100])
def estados(): prova('emdia'); abrir(); aba('Manutenção'); foto('4h-em-dia',330); diz(' | '.join(textos()))
def teclado_(): bater(achar('Registrar serviço')); bater(achar('Adicionar peça')); b=achar('Peça'); sh('input','tap',str(b[0]+90),str(b[3]+94)); time.sleep(2); foto('4i-teclado',300); diz('abas com teclado: '+' | '.join(textos())[-200:])


# 5: banco com defeito
def md5(): return sh('md5sum /sdcard/Download/CarDashboard-backup.zip')[:32]
def cabecalho_ruim():
    m=md5(); sh('am','force-stop',P); time.sleep(1); diz(sh(f'run-as {P} sh -c "rm -f databases/consumo.db-wal databases/consumo.db-shm; dd if=/dev/zero of=databases/consumo.db bs=4096 count=1 conv=notrunc 2>&1 | tail -1"'))
    abrir(); aba('Agora'); foto('5a-defeito',300); diz(' | '.join(textos())[:500]); diz(sh(f'run-as {P} ls -la databases')); diz(sh(f'run-as {P} grep -o "bancoEstragado.*" shared_prefs/config.xml'))
    data('071912002027.00'); sh(f'cmd jobscheduler run -f {P} 1'); time.sleep(5); diz(f'automatico nao gravou: {m==md5()}')
    abrir(); aba('Agora'); bater(achar('Restaurar backup')); foto('5b-parado',300); bater(achar('Fazer backup agora')); diz('pergunta: '+' | '.join(textos())[-250:]); confirmar('Cancelar'); diz(f'nem o botao: {m==md5()}')
    ir('Restaurar um backup'); time.sleep(3); pasta(); bater(achar('CarDashboard-backup')); time.sleep(4); confirmar('Restaurar'); time.sleep(5); diz(' | '.join(textos())[-300:]); confirmar('OK'); diz('agora: '+' | '.join(textos())[:200])
    B=despejo(puxar('e2.db'))
    for t in A: diz(f'{t}: {len(A[t])} linhas, iguais={A[t]==B[t]}')
def meio_ruim():
    """Uma folha da tabela de viagens: o app abre, fecha ao ler as viagens e, na volta, avisa."""
    abrir(); x=puxar('g1.db'); x.execute('PRAGMA wal_checkpoint(TRUNCATE)'); x.close(); inteiro=open('g1.db','rb').read(); escolhida=None
    for n in range(2,len(inteiro)//4096+1):
        open('g2.db','wb').write(inteiro[:(n-1)*4096]+bytes(4096)+inteiro[n*4096:]); y=sqlite3.connect('g2.db')
        def le(q):
            try: y.execute(q).fetchall(); return True
            except Exception: return False
        if inteiro[(n-1)*4096]==13 and le('SELECT * FROM carro') and le('SELECT * FROM amostra') and le('SELECT * FROM servico') and le('SELECT * FROM plano') and le('SELECT * FROM hodometro') and le('SELECT * FROM peca') and not le('SELECT * FROM viagem'): escolhida=n; y.close(); break
        y.close()
    diz(f'pagina {escolhida} de {len(inteiro)//4096}'); banco('g2.db'); abrir(); aba('Agora'); diz('abriu: '+' | '.join(textos())[:120]); diz('notificacao: '+sh('dumpsys notification --noredact | grep -E "android.title=|android.text=" | grep -iE "backup|defeito"')[:300]); bater(achar('Viagens',exato=True)); time.sleep(4); diz('depois da aba: vivo="'+sh('pidof',P)+'" '+' | '.join(textos())[:200])
    sh('input keyevent 3'); abrir(); aba('Agora') if achar('Agora',exato=True) else None; foto('5c-segunda-vez',300); diz(' | '.join(textos())[:400]); diz(sh(f'run-as {P} ls databases')); abrir(); aba('Viagens'); diz('viagens: '+' | '.join(textos())[:200])
    n=puxar('g3.db'); diz(f"recuperadas {n.execute('SELECT count(*) FROM viagem').fetchone()} de 204, {n.execute('SELECT count(*) FROM peca').fetchone()} de 16 pecas, {n.execute('PRAGMA integrity_check').fetchone()}")
    abrir(); aba('Manutenção'); diz('manutencao: '+' | '.join(textos())[:200]); sh(f'cmd jobscheduler run -f {P} 1'); time.sleep(5); sh('cmd statusbar expand-notifications'); time.sleep(2); foto('5d-parado',240); diz('avisos: '+' | '.join(textos())[150:500]); sh('cmd statusbar collapse'); abrir()
    aba('Agora'); bater(achar('Continuar assim')); diz(' | '.join(textos())[-250:]); confirmar('Continuar'); time.sleep(1); diz('continuou: '+' | '.join(textos())[:200])

# 6: notificação com formulário aberto, câmera com o formulário vazio, troca de nota
def aviso_no_meio():
    abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); digitar('Mão de obra','123'); fechar(); diz(sh(f'cmd jobscheduler run -f {P} 1')); time.sleep(4); sh('cmd statusbar expand-notifications'); time.sleep(2); foto('6a-aviso',300)
    bater(achar('Revisão em')); time.sleep(3); diz('tocou no aviso: '+' | '.join(textos())[:200]); bater(achar('Registrar serviço')); time.sleep(1); foto('6b-continua',300); diz(' | '.join(textos()))
    # o botão Registrar, com a tela da peça aberta e o app na frente
    prova('passou'); abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('Adicionar peça')); digitar('Peça','Velas'); fechar(); diz(sh(f'cmd jobscheduler run -f {P} 1')); time.sleep(5); sh('cmd statusbar expand-notifications'); time.sleep(2); diz('segundo aviso: '+' | '.join(textos())[170:600]); bater(achar('Registrar',exato=True)); time.sleep(3); foto('6c-peca-continua',300); diz('registrar: '+' | '.join(textos()))
def dois_rascunhos():
    semear(); abrir(); aba('Manutenção'); aba('Serviços'); bater(achar('22/05')); digitar('Mão de obra','77'); fechar(); sh('input keyevent 3'); time.sleep(1); prova('passou'); abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); digitar('Mão de obra','20'); fechar(); sh('input keyevent 3'); time.sleep(1)
    sh('am','force-stop',P); abrir(); aba('Manutenção'); aba('Serviços'); bater(achar('22/05')); diz('correcao: '+' | '.join(textos())[:120]+' ... '+' | '.join(textos())[-90:]); sh('input keyevent 4'); time.sleep(1); confirmar('Descartar'); bater(achar('Registrar serviço')); diz('novo: '+' | '.join(textos())[:90]+' ... '+' | '.join(textos())[-90:])
def camera_vazia():
    [sh('pm','grant','com.android.camera2','android.permission.'+x) for x in ('CAMERA','RECORD_AUDIO','ACCESS_FINE_LOCATION','ACCESS_COARSE_LOCATION')]
    semear(); abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('Adicionar peça')); bater(achar('Tirar foto')); time.sleep(8); sh('am','kill',P); time.sleep(1); diz('processo com a camera na frente: "'+sh('pidof',P)+'"')
    for q in ('Next','NEXT','Shutter'):
        if achar(q): bater(achar(q)); time.sleep(5)
    if achar('Done'): bater(achar('Done')); time.sleep(7)
    foto('6d-voltou-da-camera',300); diz(' | '.join(textos())); diz(sh(f'run-as {P} ls files/notas'))
def trocar_nota():
    subir(1); digitar('Peça','Velas'); fechar(); bater(achar('Adicionar',exato=True)); time.sleep(1); bater(achar('Adicionar peça')); digitar('Peça','Correia'); fechar(); bater(achar('Adicionar',exato=True)); time.sleep(1); diz('duas: '+' | '.join(textos()))
    open('x.pdf','wb').write(b'%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF'); adb('push','x.pdf','/sdcard/Download/recibo.pdf')
    bater(achar('Velas')); time.sleep(1); ir('Remover',exato=True); ir('Foto ou PDF'); time.sleep(3); pasta(); bater(achar('recibo.pdf')); time.sleep(3); bater(achar('Salvar peça')); foto('6e-trocar-nota',300); diz('pergunta: '+' | '.join(textos())[-200:]); confirmar('Trocar em todas'); time.sleep(1); bater(achar('Salvar serviço')); time.sleep(2); diz(' | '.join(textos())[:200])
    x=puxar('h1.db'); diz(x.execute('SELECT servico,nome,nota FROM peca ORDER BY id DESC LIMIT 2').fetchall())
def sugestoes():
    abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('Adicionar peça')); bater(achar('Bateria')); fechar(); diz('bateria: '+' | '.join(textos())); digitar('Peça','Disco'); fechar(); bater(achar('Discos de freio')); fechar(); diz('nunca usada: '+' | '.join(textos()))

# 7: correções do hodômetro, começo da contagem, data de um serviço e migração
def sem_ultima():
    data('071712002027.00'); limpar(); abrir(); aba('Manutenção'); digitar('No painel do carro','6896'); fechar(); digitar('Distância','10000'); fechar(); digitar('Tempo','12'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1.5); diz('errado: '+' | '.join(textos())[:400])
    bater(achar('Hodômetro:')); digitar('No painel do carro','68960'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1); diz('confere: '+' | '.join(textos())[-250:]); confirmar('Salvar assim'); time.sleep(1); foto('7a-corrigido',300); diz('corrigido: '+' | '.join(textos())[:400])
    bater(achar('Mudar')); foto('7b-plano',300); diz(' | '.join(textos())); digitar('Hodômetro nesse dia','90000'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1); diz('ainda na tela: '+' | '.join(textos())[:60]); digitar('Hodômetro nesse dia','68000'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1.5); diz('começo em 68.000: '+' | '.join(textos())[:300]); tabelas('i1.db','plano','hodometro')
def a_menos():
    semear(); abrir(); aba('Manutenção'); bater(achar('Hodômetro:')); digitar('No painel do carro','6896'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1); diz('a menos: '+' | '.join(textos())[-250:]); confirmar('Corrigir')
def so_a_data():
    semear(); abrir(); aba('Manutenção'); aba('Serviços'); bater(achar('14/11')); bater(achar('14/11/2026')); time.sleep(1.5); bater(achar('Previous month')); time.sleep(1); x=[b for t,b in nos() if t=='14']; bater(x[0]); confirmar('OK'); foto('7c-so-a-data',300); diz(' | '.join(textos()))
    bater(achar('Salvar correção')); time.sleep(1.5); diz(' | '.join(textos())[-300:]); confirmar('Salvar assim','OK') if achar('Salvar assim') or achar('SALVAR ASSIM') else None; tabelas('i2.db','servico','hodometro')
def acima():
    """Serviço de ontem com mais km que o calculado."""
    semear(); abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('17/07/2027')); time.sleep(1.5); x=[b for t,b in nos() if t=='16']; bater(x[0]); confirmar('OK'); digitar('Hodômetro','69400'); fechar(); digitar('Mão de obra','100'); fechar(); bater(achar('Salvar serviço')); time.sleep(1); foto('7d-acima',300); diz(' | '.join(textos())[-350:]); confirmar('Salvar assim'); time.sleep(1.5); diz(' | '.join(textos())[:400]); tabelas('i3.db','hodometro')
def tarde_a_menos():
    """Revisão de ontem com um número a menos, e o aviso no cartão quando a conta começa acima do hodômetro."""
    semear(); abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); bater(achar('17/07/2027')); time.sleep(1.5); x=[b for t,b in nos() if t=='16']; bater(x[0]); confirmar('OK'); digitar('Hodômetro','68000'); fechar(); bater(achar('Salvar serviço')); time.sleep(1); diz('ontem a menos: '+' | '.join(textos())[-200:]); confirmar('Corrigir'); sh('input keyevent 4'); time.sleep(1); confirmar('Descartar')
    limpar(); abrir(); aba('Manutenção'); digitar('No painel do carro','689600'); fechar(); digitar('Distância','10000'); fechar(); bater(achar('Salvar',exato=True)); time.sleep(1.5); data('071912002027.00'); abrir(); aba('Manutenção'); bater(achar('Registrar serviço')); digitar('Hodômetro','68990'); fechar(); digitar('Mão de obra','10'); fechar(); bater(achar('Salvar serviço')); time.sleep(1); diz('pergunta: '+' | '.join(textos())[-200:]); confirmar('Salvar assim'); time.sleep(1.5); foto('7f-comeco-acima',300); diz(' | '.join(textos())[:500])
def migrar():
    """O banco da versão que o motorista usa hoje, sem as tabelas novas."""
    x=puxar('j1.db'); y=sqlite3.connect('j3.db'); x.backup(y)
    for t in ('plano','hodometro','servico','peca','aviso'): y.execute('DROP TABLE '+t)
    y.execute('PRAGMA user_version=3'); y.commit(); V=despejo(y); y.close(); limpar(); abrir(); banco('j3.db'); abrir(); aba('Agora'); diz(' | '.join(textos())[:300]); aba('Manutenção'); diz('primeiro uso: '+' | '.join(textos())[:200]); z=puxar('j4.db'); N=despejo(z)
    for t in V: diz(f'{t}: {len(V[t])} linhas, iguais={V[t]==N[t]}')
    diz(f"versao {z.execute('PRAGMA user_version').fetchone()} novas {[t for t in N if t not in V]} {z.execute('PRAGMA integrity_check').fetchone()}")
def motor_ligado():
    semear(); prova('dirigindo'); abrir(); aba('Agora'); diz('motor: '+' | '.join(textos())[:200]); aba('Ajustes'); ir('Backup no Google Drive'); ir('Restaurar um backup'); time.sleep(1); foto('7e-motor-ligado',250); diz(' | '.join(textos())[-150:])

for f in {'1':(semear,corrigir,limite,hodometro),'2':(primeiro,grande,fold),'3':(semear,guardar,ruim,restaurar,voltar,porCima,fechado,interrompida),'4':(semear,notas,camera,compartilhada,estados,teclado_),'5':(semear,guardar,cabecalho_ruim,meio_ruim),'6':(semear,aviso_no_meio,dois_rascunhos,camera_vazia,trocar_nota,sugestoes),'7':(sem_ultima,a_menos,so_a_data,acima,tarde_a_menos,migrar,motor_ligado)}[PARTE]: seguro(f)
relato.append('DIARIO '+sh(f'run-as {P} tail -c 2500 files/diario.txt'))
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:40]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato)); print(relato[-1])
