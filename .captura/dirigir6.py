import sys
exec(open('.captura/dirigir4.py').read().split('def semear()')[0])
def logs(): return [l[l.index('PROVA'):].replace('PROVA   : ','')[:260] for l in adb('logcat','-d','-s','PROVA:I').splitlines() if 'PROVA' in l]
def grande(n,larg=900,q=62):
    im=Image.open(io.BytesIO(adb('exec-out','screencap','-p',b=True))).convert('RGB'); im=im.resize((larg,im.height*larg//im.width),Image.LANCZOS); im.save(f'.captura/fotos/{n}.webp',quality=q,method=6)
# 1: o que vai para a central e o widget
def imagens(): adb('logcat','-c'); prova('imagens','1'); grande('1a-imagens'); prova('imagens','2'); time.sleep(1); grande('1b-estados',620,50); [diz(x) for x in logs()]
def cartao(): adb('logcat','-c'); prova('cartao'); time.sleep(13); [diz(x) for x in logs()]
def widget():
    sh(f'appwidget grantbind --package {P} --user 0'); prova('widget'); time.sleep(4); b=achar('Temperatura externa',exato=True); diz(f'botao do widget: {b}'); bater(b); time.sleep(3); grande('1c-widget',700); diz(' | '.join(textos()))
# 2: celular
def atualizada():
    """Viagem em andamento gravada pela versão anterior, com a faixa do ar de admissão (43 a 58 °C)."""
    limpar(); prova('dirigindo'); time.sleep(7); x=puxar('a.db'); e=json.loads(x.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0]); diz('gravado: '+json.dumps({k:e.get(k) for k in('externa','ar')}))
    del e['externa']; e['ar']={'min':43.0,'max':58.0,'soma':51000.0,'segundos':1000.0}; x.execute('UPDATE carro SET estado=? WHERE id=1',(json.dumps(e),)); x.commit(); x.execute('PRAGMA wal_checkpoint(TRUNCATE)'); x.close(); km=e['a']['km']
    banco('a.db'); abrir(); diz('antes de andar: '+' | '.join(textos())); prova('dirigindo'); time.sleep(3); abrir(); descer(1); grande('2a-agora',620); diz('andando: '+' | '.join(textos()))
    y=puxar('b.db'); f=json.loads(y.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0]); diz('depois: '+json.dumps({k:f.get(k) for k in('externa','ar')})+f" viagem {km:.3f} -> {f['a']['km']:.3f} km")
def ignicao():
    """Ignição ligada e motor desligado: mostra a temperatura, ainda sem mínima e máxima."""
    limpar(); prova('ignicao'); time.sleep(2); abrir(); descer(2); foto('2h-ignicao',360); diz('ignicao: '+' | '.join(textos()))
    sh('settings put system font_scale 1.3'); time.sleep(4); descer(3); foto('2i-ignicao-letra',360); sh('settings put system font_scale 1.0'); time.sleep(2)
def simular():
    limpar(); abrir(); aba('Ajustes'); ir('Simular um carro'); time.sleep(25); aba('Agora'); diz('simulado: '+' | '.join(textos())); grande('2b-simulado',620)
def sensores():
    aba('Ajustes'); ir('Sensores do carro'); bater(achar('Testar por 60')); time.sleep(70); descer(1); foto('2c-sensores',330); vistos=[]
    for _ in range(4): vistos+= [t for t in textos() if t not in vistos]; descer(1)
    diz('sensores: '+' | '.join(vistos)); foto('2d-sensores',330); sh('input keyevent 4')
def letra():
    sh('am','force-stop',P); sh('settings put system font_scale 1.3'); time.sleep(3); abrir(); aba('Agora'); descer(3); foto('2e-letra',360); diz(' | '.join(textos())); sh('settings put system font_scale 1.0'); time.sleep(2)
def fold(): sh('am','force-stop',P); tela(1968,2184,368); abrir(); aba('Agora'); foto('2f-aberto',420); tela(1080,2520,420)
def estreito(): sh('am','force-stop',P); tela(1080,2520,500); abrir(); aba('Agora'); descer(3); foto('2g-zoom',330); diz(' | '.join(textos())); tela(1080,2520,420)
for f in {'1':(imagens,cartao,widget),'2':(atualizada,ignicao,simular,sensores,letra,fold,estreito)}[PARTE]: seguro(f)
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:25]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato))
