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
def a4(classe='ProvaActivity',n='5',rapido=False):
    adb('shell',f'run-as {P} '+('touch files/rapido' if rapido else 'rm -f files/rapido'))
    adb('shell','am','force-stop',P); time.sleep(1); adb('shell',f'am start -W -n {P}/com.cardashboard.app.{classe} --es o widget'); time.sleep(7); adb('logcat','-c')
    ps=[]
    for nome in ('Viagem','Tanque','Total','Temperatura do ar'):
        x=[b for t,b in nos() if t==nome]; ps.append(((x[0][0]+x[0][2])//2,(x[0][1]+x[0][3])//2) if x else None)
    relato.append(f'== {classe} rapido={rapido}'); adb('logcat','-c')
    for i in (3,1,2): adb('shell',f'input tap {ps[i][0]} {ps[i][1]}'); time.sleep(4)
    adb('shell',' ; '.join(f'input tap {ps[i][0]} {ps[i][1]}' for i in (0,1,2,3,0,1,2,3,1))); time.sleep(8)
    relato.append(f'gravado {vista()}'); relato.extend(l[6:18]+l[30:110] for l in adb('logcat','-d','-s','PROVA:I').splitlines() if 'PROVA' in l and 'W id' not in l); foto(f'{n}-widget',300)
def a7(): a4('ProvaWidget','6')
def a8(): a4('ProvaActivity','7',True)
def a9(): a4('ProvaWidget','8',True)
def a5():
    adb('shell','am','force-stop',P); abrir(); time.sleep(1); foto('6-agora',420); relato.append(' | '.join(textos())); adb('shell','input swipe 540 1900 540 700 300'); time.sleep(1)
    tocar('Zerar',0); time.sleep(1); relato.append('zerar: '+' | '.join(textos())[:200]); tocar('Desfazer'); time.sleep(1); tocar('DESFAZER') if any(t=='DESFAZER' for t in textos()) else None
def a6():
    tocar('Ajustes'); adb('shell','input swipe 540 1900 540 700 300'); time.sleep(1); tocar('Simular um carro'); time.sleep(40); b=(180,2400); adb('shell','input tap 180 2380'); time.sleep(2); foto('8-simulacao',380)
def ver(q): relato.append(f'{q}: versao '+adb('shell',f'run-as {P} sqlite3 databases/consumo.db "PRAGMA user_version; SELECT count(*),sum(semPreco) FROM viagem; SELECT count(*),sum(km IS NULL) FROM amostra"').replace('\n',' ')[:200])
def baixar(arq):
    adb('shell','am','force-stop',P); subprocess.run(f'adb exec-out run-as {P} cat databases/consumo.db > {arq}; adb exec-out run-as {P} cat databases/consumo.db-wal > {arq}-wal; [ -s {arq}-wal ] || rm -f {arq}-wal',shell=True); x=sqlite3.connect(arq)
    return x.execute('PRAGMA user_version').fetchone(),x.execute('SELECT count(*),sum(semPreco) FROM viagem').fetchone(),x.execute('SELECT count(*),sum(km IS NULL) FROM amostra').fetchone()
def b1():
    x=sqlite3.connect('c1.db'); relato.append(f"antes {x.execute('PRAGMA user_version').fetchone()} viagens {x.execute('SELECT count(*) FROM viagem').fetchone()} amostras {x.execute('SELECT count(*) FROM amostra').fetchone()}"); x.close()
    prova('banco'); relato.append(adb('shell',f'run-as {P} cat files/banco.txt')); relato.append(f'1 para 3: {baixar("d1.db")}')
def b2():
    import shutil; shutil.copy('c1.db','c3.db'); x=sqlite3.connect('c3.db')
    for c in ('km','litros'): x.execute(f'ALTER TABLE amostra ADD COLUMN {c} REAL')
    x.execute('PRAGMA user_version=2'); e=json.loads(x.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0]); p=x.execute('SELECT MIN(t) FROM abastecimento').fetchone()[0]
    ts=[r[0] for r in x.execute("SELECT inicio FROM viagem WHERE tipo='A' AND fim<=? ORDER BY inicio",(p,))]; z=ts[len(ts)//2]-60000; e['geral']['inicio']=z
    x.execute('UPDATE carro SET estado=? WHERE id=1',(json.dumps(e),)); x.commit(); relato.append(f"zerado no meio: {len(ts)} viagens antes, esperado {x.execute(chr(83)+'ELECT TOTAL(km) FROM viagem WHERE tipo=? AND inicio>=? AND fim<=?',('A',z,p)).fetchone()}"); x.close()
    banco('c3.db'); prova('banco'); relato.append(adb('shell',f'run-as {P} cat files/banco.txt')); relato.append(f'2 para 3: {baixar("d3.db")}'); banco('c1.db')
for f in (b1,b2,a3,a5): seguro(f)
relato.append(adb('logcat','-d','-s','PROVA:I').replace('\r','')[-9000:])
d=(adb('shell','am','force-stop',P),subprocess.run(f'adb exec-out run-as {P} cat databases/consumo.db > z.db; adb exec-out run-as {P} cat databases/consumo.db-wal > z.db-wal; [ -s z.db-wal ] || rm -f z.db-wal',shell=True),sqlite3.connect('z.db'))[2]
relato.append('geral '+str(json.loads(d.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0])['geral'])+' antes do primeiro: '+str(d.execute("SELECT TOTAL(km) FROM viagem WHERE tipo='A' AND fim<=(SELECT MIN(t) FROM abastecimento)").fetchone()))
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:30]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato)); print('\n'.join(relato))
