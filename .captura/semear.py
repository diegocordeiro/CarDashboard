# Dados de exemplo no formato da versão 1 do banco. Com "2", completa as amostras de uma viagem no formato novo.
import json,sqlite3,sys,time,random
random.seed(7); arq=sys.argv[1]; M=60000; D=86400000
agora=int(open('.captura/agora').read()) if len(sys.argv)>2 else int(time.time()*1000)
open('.captura/agora','w').write(str(agora)); hoje=agora//D*D
db=sqlite3.connect(arq)
ontem=hoje-D+18*60*M+10*M
if len(sys.argv)>2:
    print('versao',db.execute('PRAGMA user_version').fetchone(),'amostras',db.execute('SELECT count(*),sum(km IS NULL) FROM amostra').fetchone())
    db.execute('DELETE FROM amostra WHERE t BETWEEN ? AND ?',(ontem,ontem+42*M)); alvo=[5.4,7.8,9.6,12.8,14.2,8.1,6.9,11.7,None,17.0,16.1,12.2,9.0,13.4]
    for i in range(168):
        k=alvo[i//12]
        if k: km=.17; db.execute('INSERT INTO amostra VALUES(1,?,?,?,?)',(ontem+(i+1)*15000,k,km,km/k))
    db.commit(); sys.exit()
for q in ["CREATE TABLE carro(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT NOT NULL, tanque REAL, cilindrada REAL NOT NULL, calibracao REAL NOT NULL, fator REAL NOT NULL, bluetooth TEXT, estado TEXT)",
"CREATE TABLE abastecimento(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, t INTEGER NOT NULL, litros REAL NOT NULL, combustivel TEXT NOT NULL, preco REAL NOT NULL, encheu INTEGER NOT NULL, etanol REAL NOT NULL, antes TEXT)",
"CREATE TABLE viagem(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, tipo TEXT NOT NULL, inicio INTEGER NOT NULL, fim INTEGER NOT NULL, km REAL NOT NULL, litros REAL NOT NULL, custo REAL NOT NULL)",
"CREATE TABLE amostra(carro INTEGER NOT NULL, t INTEGER NOT NULL, kml REAL NOT NULL)","CREATE INDEX i_viagem ON viagem(carro, tipo, fim)","CREATE INDEX i_amostra ON amostra(carro, t)","PRAGMA user_version=1"]: db.execute(q)
trip=lambda km,l,c,i:dict(km=km,litros=l,custo=c,inicio=i)
def estado(a,b,motor): return json.dumps(dict(a=a,b=b,geral=trip(5230,560,3100,1),tanque=dict(litros=35.2,etanol=.34,preco=6.13),motor=motor,referencia=True,parciais=0.0,confianca="A_CONFIRMAR"))
f=[hoje-30*D+12*60*M,hoje-25*D+12*60*M,hoje-16*D+12*60*M,hoje-4*D+12*60*M]
e=estado(trip(12.4,1.2,7.36,agora-34*M),trip(214,22.8,139.76,f[3]),agora-4*M)
db.execute("INSERT INTO carro VALUES(1,'ix35',58,2,1,1,NULL,?)",(e,))
for t,l,c,p,et in ((f[0],40,'GASOLINA',6.09,32),(f[1],44,'ETANOL',3.99,100),(f[2],47.5,'GASOLINA',6.19,32),(f[3],46.37,'GASOLINA',6.19,32)):
    db.execute("INSERT INTO abastecimento(carro,t,litros,combustivel,preco,encheu,etanol,antes) VALUES(1,?,?,?,?,1,?,?)",(t,l,c,p,et,e if t==f[3] else None))
v=lambda tipo,i,fim,km,l,c:db.execute("INSERT INTO viagem(carro,tipo,inicio,fim,km,litros,custo) VALUES(1,?,?,?,?,?,?)",(tipo,i,fim,km,l,c))
v('B',f[0],f[1],412,43.4,261.70); v('B',f[1],f[2],352,47.5,214.75); v('B',f[2],f[3],436,46.4,273.20)
def viagem(i,dur,km,l,c):
    v('A',i,i+dur*M,km,l,c)
    for k in range(dur*4): db.execute("INSERT INTO amostra VALUES(1,?,?)",(i+(k+1)*15000,max(1,min(30,random.gauss(km/l,3)))))
viagem(ontem,42,28.6,2.6,15.94); viagem(hoje-D+(7*60+48)*M,33,17.2,2.0,12.26)
viagem(hoje-2*D+(19*60+5)*M,26,14.8,1.5,9.20); viagem(hoje-2*D+(12*60+2)*M,18,6.1,.9,5.52); viagem(hoje-2*D+(7*60+50)*M,34,17.0,1.9,11.65)
for d in range(5,48):
    if d in (7,11,20): continue
    base=7.4 if 16<=d<25 else 9.4
    for h in (8,18): km=random.uniform(8,25); l=km/random.gauss(base,1); viagem(hoje-d*D+h*60*M,random.randint(18,45),km,l,l*(4.52 if 16<=d<25 else 5.9))
db.commit()

if arq=='c1.db':
    b=sqlite3.connect('c3.db'); db.backup(b)
    b.execute('DELETE FROM viagem'); b.execute('DELETE FROM abastecimento WHERE id<4')
    b.execute('UPDATE carro SET estado=?',(estado(trip(12.4,1.2,7.36,agora-75*M),trip(12.4,1.2,7.36,agora-80*M),agora-41*M),)); b.commit()
    c=sqlite3.connect('c4.db'); b.backup(c); c.execute('DELETE FROM abastecimento'); c.execute('DELETE FROM amostra')
    j=json.loads(estado(trip(0,0,0,0),trip(0,0,0,0),None)); del j['motor']; del j['tanque']['litros']; j['geral']=trip(0,0,0,0)
    c.execute('UPDATE carro SET tanque=NULL,estado=?',(json.dumps(j),)); c.commit()
