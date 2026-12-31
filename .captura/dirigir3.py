import json,re,sqlite3,subprocess,sys,time
src=open('.captura/dirigir.py').read(); exec(src[:src.index("subprocess.run(['mkdir'")])
subprocess.run(['mkdir','-p','.captura/fotos']); subprocess.run([sys.executable,'.captura/semear.py','c1.db'],check=True)
def textos(): return [t for t,_ in nos() if t]
def prova(o,p=''): adb('shell','am','force-stop',P); time.sleep(1); adb('shell',f'am start -W -n {P}/com.cardashboard.app.ProvaActivity --es o {o} --es p "{p}"'); time.sleep(4)
relato.append(adb('install','-g','app/build/outputs/apk/debug/app-debug.apk').strip()[-20:]); tela(1080,2520,420)
adb('shell',f'appwidget grantbind --package {P} --user 0'); banco('c1.db')
def seguro(f):
    try: f()
    except Exception as e: relato.append(f'ERRO {f.__name__}: {e!r}')
def a1(): prova('imagens','1'); foto('1-imagens',520)
def a2(): prova('imagens','2'); pass
def a3(): prova('cartao'); time.sleep(12)
def vista(): return re.findall(r'name="vista" value="(\d)"',adb('shell',f'run-as {P} cat shared_prefs/config.xml'))
def a4(classe='ProvaActivity',n='5'):
    adb('shell','am','force-stop',P); time.sleep(1); adb('shell',f'am start -W -n {P}/com.cardashboard.app.{classe} --es o widget'); time.sleep(7); relato.append(f'== {classe}')
    for nome,qual in (('Temperatura do ar',0),('Tanque',1),('Total',0)):
        x=[b for t,b in nos() if t==nome]
        if len(x)<=qual: relato.append(f'sem {nome}: '+' | '.join(t for t,_ in nos() if t)[:300]); continue
        b=x[qual]; adb('logcat','-c'); adb('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(7)
        relato.append(f'{nome}: {vista()} | '+' | '.join(t[:22] for t,_ in nos() if ': ' in t)[:120])
        g=[l[19:230] for l in adb('logcat','-d').splitlines() if re.search('widget|RemoteViews|TooLarge|DeadObject|Parcel|!!!',l,re.I) and 'uiautomator' not in l]; relato.extend(g[:9])
    foto(f'{n}-widget',420)
def a7(): a4('ProvaWidget','6')
def a5():
    adb('shell','am','force-stop',P); abrir(); time.sleep(1); foto('6-agora',420); relato.append(' | '.join(textos())); adb('shell','input swipe 540 1900 540 700 300'); time.sleep(1)
    tocar('Zerar',0); time.sleep(1); relato.append('zerar: '+' | '.join(textos())[:200]); tocar('Desfazer'); time.sleep(1); tocar('DESFAZER') if any(t=='DESFAZER' for t in textos()) else None
def a6():
    tocar('Ajustes'); adb('shell','input swipe 540 1900 540 700 300'); time.sleep(1); tocar('Simular um carro'); time.sleep(40); b=(180,2400); adb('shell','input tap 180 2380'); time.sleep(2); foto('8-simulacao',380)
for f in (a4,a7): seguro(f)
relato.append(adb('logcat','-d','-s','PROVA:I').replace('\r','')[-9000:])
d=(adb('shell','am','force-stop',P),subprocess.run(f'adb exec-out run-as {P} cat databases/consumo.db > z.db; adb exec-out run-as {P} cat databases/consumo.db-wal > z.db-wal; [ -s z.db-wal ] || rm -f z.db-wal',shell=True),sqlite3.connect('z.db'))[2]
relato.append('geral '+str(json.loads(d.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0])['geral'])+' antes do primeiro: '+str(d.execute("SELECT TOTAL(km) FROM viagem WHERE tipo='A' AND fim<=(SELECT MIN(t) FROM abastecimento)").fetchone()))
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:30]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato)); print('\n'.join(relato))
