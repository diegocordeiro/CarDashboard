import sys
exec(open('.captura/dirigir4.py').read().split('def semear()')[0])
def logs(): return [l[l.index('PROVA'):].replace('PROVA   : ','')[:260] for l in adb('logcat','-d','-s','PROVA:I').splitlines() if 'PROVA' in l]
def grande(n,larg=900,q=62):
    im=Image.open(io.BytesIO(adb('exec-out','screencap','-p',b=True))).convert('RGB'); im=im.resize((larg,im.height*larg//im.width),Image.LANCZOS); im.save(f'.captura/fotos/{n}.webp',quality=q,method=6)
def arquivo(c): return subprocess.run(f'adb exec-out run-as {P} {c}',shell=True,capture_output=True,text=True).stdout
# 1: o que vai para a central
def imagens(): adb('logcat','-c'); prova('imagens','1'); grande('1a-imagens',760,55)
def cartao(): adb('logcat','-c'); prova('cartao'); time.sleep(13); [diz(x) for x in logs()]
def ajustes():
    limpar(); abrir(); aba('Ajustes'); b=procurar('Buscar a mistura no carro'); descer(1,1500,1100); foto('1b-ajustes',360)
    sh('settings put system font_scale 1.3'); time.sleep(3); abrir(); aba('Ajustes'); procurar('Buscar a mistura no carro'); descer(1,1500,1100); foto('1c-ajustes-letra',360); sh('settings put system font_scale 1.0'); time.sleep(2)
# 2: a busca no carro simulado
def busca():
    limpar(); abrir(); aba('Ajustes'); ir('Sensores do carro'); diz('antes: '+' | '.join(textos())); foto('2a-antes',330); sh('input keyevent 4'); time.sleep(1)
    subir(3); ir('Simular um carro'); t0=time.time(); time.sleep(6); subir(3); ir('Sensores do carro'); time.sleep(max(0,t0+20-time.time())); diz('aos 20 s: '+' | '.join(textos())); foto('2b-andamento',330)
    while time.time()-t0<215: time.sleep(5)
    diz('depois da rodada: '+' | '.join(textos())); foto('2c-rodada',360)
    diz('pasta: '+arquivo('ls -la files/mistura')); nomes=arquivo('ls files/mistura').split()
    for n in nomes:
        s=arquivo(f'cat files/mistura/{n}'); ls=s.splitlines(); diz(f'== {n}: {len(ls)} linhas'); [diz(l[:200]) for l in ls[:9]+[x for x in ls if '22E005' in x or 'demorou' in x]]
    adb('logcat','-c'); bater(achar('Enviar as respostas')); time.sleep(4); diz('enviar: '+' | '.join(textos())[:300]); foto('2d-enviar',300)
    arq=sh('ls -t /sdcard/Download | head -1'); diz('arquivo enviado '+arq); [diz(l[:220]) for l in sh(f'head -14 /sdcard/Download/{arq}').splitlines()]; diz('linhas '+sh(f'wc -l /sdcard/Download/{arq}'))
    sh('input keyevent 4'); time.sleep(1)
def agora(): abrir(); aba('Agora'); diz('agora: '+' | '.join(textos()))
def desligar():
    aba('Ajustes'); ir('Buscar a mistura no carro'); subir(3); ir('Sensores do carro'); diz('desligada: '+' | '.join(textos())); sh('input keyevent 4'); time.sleep(1); ir('Buscar a mistura no carro'); subir(3); ir('Sensores do carro'); diz('ligada de novo: '+' | '.join(textos()))
def recusa():
    """Um leitor que recusou: a tela explica, e desligar e ligar a chave tenta de novo."""
    sh('am','force-stop',P); n=[x for x in arquivo('ls files/mistura').split() if x.endswith('.txt')][0]
    subprocess.run(f'''adb shell "run-as {P} sh -c 'echo \\"ultima=;rodadas=0;espera=0;aceitas=;puladas=;suspeita=;suspeitaMs=0;falhas=2;fim=RECUSADA\\" > files/mistura/1.txt'"''',shell=True)
    abrir(); aba('Ajustes'); ir('Sensores do carro'); diz('recusada: '+' | '.join(textos())); foto('2e-recusada',330); sh('input keyevent 4'); time.sleep(1)
    subir(3); ir('Buscar a mistura no carro'); ir('Buscar a mistura no carro'); subir(3); ir('Sensores do carro'); diz('depois de ligar de novo: '+' | '.join(textos())); diz(arquivo('cat files/mistura/1.txt'))
def letra():
    sh('am','force-stop',P); sh('settings put system font_scale 1.3'); tela(1080,2520,500); time.sleep(3); abrir(); aba('Ajustes'); ir('Sensores do carro'); foto('2f-letra',330); diz(' | '.join(textos())); sh('settings put system font_scale 1.0'); tela(1080,2520,420); time.sleep(2)
def matar():
    """O Android fecha o app no meio de uma rodada: a busca continua de onde parou."""
    def simular(): abrir(); aba('Ajustes'); subir(3); ir('Simular um carro'); time.sleep(3); subir(3); ir('Sensores do carro')
    simular(); time.sleep(50); diz('antes de fechar: '+' | '.join(textos()))
    sh('run-as',P,'kill','-9',sh('pidof',P).strip()); time.sleep(3)
    for n in arquivo('ls files/mistura').split(): x=arquivo(f'cat files/mistura/{n}'); diz(f'{n} depois de fechar: '+(x if n.endswith('.txt') else f'{len(x.splitlines())} linhas, ultima: {x[-90:]!r}'))
    simular(); time.sleep(25); diz('depois de abrir de novo: '+' | '.join(textos())); foto('2g-continua',330)
    for n in arquivo('ls files/mistura').split():
        x=arquivo(f'cat files/mistura/{n}'); diz(f'{n}: '+(x if n.endswith('.txt') else f'{len(x.splitlines())} linhas, tortas: {sum(l.count(";")!=6 for l in x.splitlines())}'))
for f in {'1':(imagens,cartao,ajustes),'2':(busca,agora,desligar,recusa,matar,letra)}[PARTE]: seguro(f)
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:25]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato))
