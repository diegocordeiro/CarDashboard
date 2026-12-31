# Estado gravado por uma versão sem os contadores: abasteceu a R$ 59,90 no meio de uma viagem e rodou mais.
import json,sqlite3,time
M=60000; agora=int(time.time()*1000); db=sqlite3.connect('s1.db')
for q in ["CREATE TABLE carro(id INTEGER PRIMARY KEY AUTOINCREMENT, nome TEXT NOT NULL, tanque REAL, cilindrada REAL NOT NULL, calibracao REAL NOT NULL, fator REAL NOT NULL, bluetooth TEXT, estado TEXT)",
"CREATE TABLE abastecimento(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, t INTEGER NOT NULL, litros REAL NOT NULL, combustivel TEXT NOT NULL, preco REAL NOT NULL, encheu INTEGER NOT NULL, etanol REAL NOT NULL, antes TEXT)",
"CREATE TABLE viagem(id INTEGER PRIMARY KEY AUTOINCREMENT, carro INTEGER NOT NULL, tipo TEXT NOT NULL, inicio INTEGER NOT NULL, fim INTEGER NOT NULL, km REAL NOT NULL, litros REAL NOT NULL, custo REAL NOT NULL)",
"CREATE TABLE amostra(carro INTEGER NOT NULL, t INTEGER NOT NULL, kml REAL NOT NULL, km REAL, litros REAL)","CREATE INDEX i_viagem ON viagem(carro, tipo, fim)","CREATE INDEX i_amostra ON amostra(carro, t)","PRAGMA user_version=2"]: db.execute(q)
trip=lambda km,l,c,i:dict(km=km,litros=l,custo=c,inicio=i)
ref=agora-300*M
def est(a,b,g,litros,preco,motor): return json.dumps(dict(a=a,b=b,geral=g,tanque=dict(litros=litros,etanol=.32,preco=preco),motor=motor,referencia=True,parciais=0.0,confianca="A_CONFIRMAR"))
# antes: 10 km / 1 L da viagem 1 a R$ 6; 18 L no tanque de 58
antes=est(trip(10,1,6,ref-20*M),trip(400,40,240,ref-9000*M),trip(1000,100,600,1),18,6.0,ref)
p=(18*6+40*59.9)/58; print('preco medio errado',p)
# depois: +20 km/2 L na viagem 1, viagem 2 com 30 km/3 L, viagem 3 em aberto 10 km/1 L
db.execute("INSERT INTO carro VALUES(1,'ix35',58,2,1,1,NULL,?)",(est(trip(10,1,p,agora-10*M),trip(60,6,6*p,ref),trip(1060,106,600+6*p,1),52,p,agora-M),))
db.execute("INSERT INTO carro VALUES(2,'Simulação',55,2,1,1,NULL,NULL)"); db.execute("INSERT INTO carro VALUES(3,'Outro',45,1.6,1,1,NULL,NULL)")
db.execute("INSERT INTO abastecimento(carro,t,litros,combustivel,preco,encheu,etanol,antes) VALUES(1,?,40,'GASOLINA',59.9,1,32,?)",(ref,antes))
v=lambda t,i,f,km,l,c:db.execute("INSERT INTO viagem(carro,tipo,inicio,fim,km,litros,custo) VALUES(1,?,?,?,?,?,?)",(t,i,f,km,l,c))
v('B',ref-9000*M,ref,400,40,240); v('A',ref-1500*M,ref-1470*M,25,2.5,15); v('A',ref-20*M,ref+20*M,30,3,6+2*p); v('A',ref+100*M,ref+130*M,30,3,3*p)
db.commit()
