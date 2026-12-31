import json,re,sqlite3,subprocess,sys,time
src=open('.captura/dirigir.py').read(); exec(src[:src.index("subprocess.run(['mkdir'")])
subprocess.run(['mkdir','-p','.captura/fotos'])
relato.append(adb('install','-g','app/build/outputs/apk/debug/app-debug.apk').strip()[-20:]); tela(1080,2520,420)
def puxar(n):
    adb('shell','am','force-stop',P); time.sleep(1)
    subprocess.run(f'rm -f {n}*; for s in "" -wal; do adb exec-out run-as {P} cat databases/consumo.db$s > {n}$s; done; [ -s {n}-wal ] || rm -f {n}-wal',shell=True); return sqlite3.connect(n)
def digitar(rotulo,valor):
    tocar(rotulo); adb('shell','input keyevent 123'); adb('shell','input keyevent '+'67 '*9); adb('shell','input','text',valor); time.sleep(1)
def textos(): return [t for t,_ in nos() if t]
def bater(b): adb('shell','input','tap',str((b[0]+b[2])//2),str((b[1]+b[3])//2)); time.sleep(2)
def seguro(f):
    try: f()
    except Exception as e: relato.append(f'ERRO {f.__name__}: {e!r} | '+' | '.join(textos())[:500])
def preco():
    relato.append(subprocess.run([sys.executable,'.captura/semear2.py'],capture_output=True,text=True).stdout.strip()); banco('s1.db'); abrir()
    tocar('Viagens'); foto('1-antes',300); tocar('Tanques'); tocar('Corrigir'); digitar('59,90','5,99'); adb('shell','input keyevent 4'); time.sleep(1); foto('2-corrigindo',300)
    adb('shell','input swipe 540 1900 540 900 300'); time.sleep(1); tocar('Salvar correção'); tocar('Viagens'); foto('4-depois',300)
    d=puxar('r1.db'); q=(18*6+40*5.99)/58
    for t,i,km,l,c in d.execute("SELECT tipo,id,km,litros,custo FROM viagem ORDER BY id"):
        relato.append(f'{t}{i}: {km} km {l:.3f} L R$ {c:.2f} esperado {({2:15,3:6+2*q,4:3*q}).get(i,240):.2f}')
    e=json.loads(d.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0])
    for k,x in (('a',q),('b',6*q),('geral',600+6*q)): relato.append(f'{k}: R$ {e[k]["custo"]:.2f} esperado {x:.2f}')
    relato.append('chaves '+','.join(e)+' preco '+str(d.execute('SELECT preco,antes IS NOT NULL FROM abastecimento').fetchall()))
def segundo():
    q=(18*6+40*5.99)/58; abrir(); tocar('Agora'); tocar('Registrar abastecimento'); tocar('Etanol'); cx=[b for t,b in nos() if t in('Litros','Preço por litro')]
    for b,v in zip(cx,('30','40')):
        adb('shell','input','tap',str((b[0]+b[2])//2),str(b[3]+90)); time.sleep(1); adb('shell','input','text',v)
    adb('shell','input keyevent 4'); time.sleep(1); adb('shell','input swipe 540 1900 540 900 300'); time.sleep(1); tocar('Salvar abastecimento')
    d=puxar('r4.db'); relato.append('estado 2 '+str(json.loads(d.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0]))); relato.append('antes tem medido '+str(['medido' in json.loads(x[0]) for x in d.execute('SELECT antes FROM abastecimento WHERE antes IS NOT NULL')]))
    abrir(); tocar('Viagens'); tocar('Tanques'); foto('9-tanques2',300); tocar('Corrigir'); digitar('40,00','4'); adb('shell','input keyevent 4'); adb('shell','input swipe 540 1900 540 900 300'); time.sleep(1); tocar('Salvar correção')
    d=puxar('r5.db'); e=json.loads(d.execute('SELECT estado FROM carro WHERE id=1').fetchone()[0]); relato.append(f'preco no tanque {e["tanque"]["preco"]:.4f} esperado {(28*q+30*4)/58:.4f} referencia {e.get("referenciaBruto")} medido {e["medido"]} tanques {d.execute("SELECT km,custo FROM viagem WHERE tipo=?",("B",)).fetchall()}')
def fold():
    abrir(); tocar('Agora'); tocar('Registrar abastecimento'); b=[b for t,b in nos() if t=='Litros'][0]
    adb('shell','input','tap',str((b[0]+b[2])//2),str(b[3]+90)); time.sleep(1); adb('shell','input','text','45,5'); time.sleep(1)
    tela(1968,2184,374); time.sleep(2); t=textos(); relato.append(f'fold aberto, digitado continua: {"45,5" in t}, tela: {t[:3]}'); foto('5-fold',380)
    tela(1080,2520,420); time.sleep(2); t=textos(); relato.append(f'fold fechado, digitado continua: {"45,5" in t}')
    adb('shell','input keyevent 4'); adb('shell','input keyevent 4'); time.sleep(1); abrir(); tocar('Viagens'); tocar('Viagens'); time.sleep(1)
    a=[x for x in textos() if ' às ' in x]; tocar(a[0]); tela(1968,2184,374); time.sleep(2); relato.append(f'detalhe continua aberto: {"‹" in textos()}'); tela(1080,2520,420)
def excluir():
    adb('shell','am','force-stop',P); abrir(); tocar('Ajustes'); tocar('Editar carro'); adb('shell','input swipe 540 2000 540 600 300'); time.sleep(1); tocar('Excluir carro'); time.sleep(1)
    bater([b for t,b in nos() if t.upper()=='EXCLUIR'][-1]); tocar('Agora'); relato.append('depois de excluir, carro em uso: '+textos()[0])
    d=puxar('r2.db'); relato.append(f'carros {d.execute("SELECT id,nome FROM carro").fetchall()} viagens {d.execute("SELECT count(*) FROM viagem").fetchone()}')
def simular():
    abrir(); tocar('Ajustes'); adb('shell','input swipe 540 1900 540 700 300'); time.sleep(1); tocar('Simular um carro'); time.sleep(75); relato.append('ajustes: '+' | '.join(textos()[-14:]))
    tocar('Agora'); foto('7-simulacao',300); relato.append('agora: '+' | '.join(textos())[:300])
    d=puxar('r3.db'); e=d.execute("SELECT estado FROM carro WHERE nome='Simulação'").fetchone()[0]; relato.append('estado '+str(e)[:900]); relato.append(f'amostras {d.execute("SELECT kml,km,litros FROM amostra WHERE carro=2").fetchall()}')
    abrir(); tocar('Ajustes'); adb('shell','input swipe 540 1900 540 700 300'); time.sleep(1); tocar('Simular um carro'); time.sleep(25); tocar('Agora'); foto('8-religada',250)
    tocar('Ajustes'); adb('shell','input swipe 540 1900 540 700 300'); time.sleep(1); tocar('Simular um carro'); time.sleep(4)
    d=puxar('r6.db'); e2=json.loads(d.execute("SELECT estado FROM carro WHERE nome='Simulação'").fetchone()[0]); e1=json.loads(e); relato.append(f'religada: medido {e1["medido"]["litros"]:.4f} -> {e2["medido"]["litros"]:.4f}, geral {e1["geral"]["litros"]:.4f} -> {e2["geral"]["litros"]:.4f}')
    relato.append('leituras fora da simulacao: '+str(d.execute('SELECT count(*) FROM amostra WHERE carro<>2').fetchone())); abrir(); relato.append('reaberto: '+' | '.join(textos())[:200])
for f in (preco,segundo,simular,fold,excluir): seguro(f)
relato.append('FATAL: '+'\n'.join(adb('logcat','-d','-b','crash').splitlines()[:25]))
open('.captura/fotos/relato.txt','w').write('\n'.join(relato)); print('\n'.join(relato))
