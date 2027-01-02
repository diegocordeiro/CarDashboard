# Situação dos requisitos

- **Testado:** há teste automático da regra.
- **Em uso:** funciona na ix35, segundo o dono do projeto (28/12/2026).
- **A medir:** falta um número que confirme a meta.

| Requisito | Código | Situação |
| --- | --- | --- |
| RF-01, RF-02 Conexão automática e reconexão | `app/servico` | Em uso |
| RF-02 Resposta perdida sem perder km nem litros | `nucleo/trips/MotorConsumo.kt` | Testado; comparar os km com o hodômetro parcial do carro |
| RF-03 Detecção de sensores | `nucleo/obd`, `nucleo/calculo` | Testado e em uso |
| RF-04 Aviso de falha | `app/servico` | Em uso |
| RF-05 a RF-09 Consumo e trips | `nucleo/calculo`, `nucleo/trips` | Testado |
| RF-10 a RF-12 Cartão e abas no Android Auto | `app/carro`, `app/painel` | Novo desenho; a confirmar no carro ([spec](carro/spec.md)) |
| RF-13 Widget | `app/carro` | No celular. No carro, só quando o Android Auto aceitar widgets |
| RF-14 Abastecimento | `nucleo/trips`, `app/telas` | Regra testada. Só o último pode ser corrigido ou excluído |
| RF-15 a RF-18 Mistura, calibração, custo e autonomia | `nucleo` | Testado |
| RF-15 Busca da mistura no motor | `nucleo/obd/BuscaMistura.kt`, `app/servico/Busca.kt` | Regras testadas com leitores simulados. Falta ver se o leitor e o motor da ix35 respondem ([spec](mistura/spec.md)) |
| RF-19 Histórico | `nucleo/trips/Historico.kt`, `app/dados`, `app/telas` | Regras testadas; telas a confirmar no celular ([spec](telas/spec.md)) |
| RF-20 Etanol na gasolina | `nucleo/calculo`, `app/dados` | Testado |
| RF-21 Vários carros | `nucleo/trips`, `app/dados` | Regra testada |
| RNF-01, 02, 07, 08 Precisão, ritmo e bateria | | A medir |
| RNF-05 Só leitura | `nucleo/obd/PoliticaComandos.kt`, `nucleo/obd/PerguntasMotor.kt` | Testado |
| Retomada depois de uma pausa (RF-07) | `nucleo/obd/CicloColeta.kt` | Testado no simulador; confirmar no carro |
| RF-23 Temperatura externa | `nucleo/obd`, `nucleo/trips`, `app/painel` | Regra testada; o sensor respondeu na ix35. O descarte da faixa do ar de admissão foi conferido em um celular virtual. Falta ver se o valor acompanha o tempo lá fora |
| RF-22 Registro de diagnóstico | `app/servico/Diario.kt` | A confirmar no celular |
| RF-24 a RF-27, RF-29 Serviços, hodômetro, revisão, desgaste e custos | `nucleo/manutencao`, `app/dados`, `app/telas` | Regras testadas; telas conferidas em um celular virtual ([spec](manutencao/spec.md)) |
| RF-28 Avisos de manutenção | `nucleo/manutencao`, `app/servico` | Regras testadas; falta receber um no fim de uma viagem real |
| RF-30 Backup e restauração | `nucleo/backup`, `app/servico` | Formato testado; ida e volta conferida em um celular virtual, sem o Google Drive ([spec](backup/spec.md)) |

## Limites conhecidos

- Só Bluetooth clássico. Leitores BLE não funcionam.
- O custo começa a contar depois do primeiro abastecimento registrado, quando o app conhece o preço.
- O etanol do posto tem um pouco de água, que a fórmula ignora. Um tanque só de etanol pode pedir calibração diferente de um só de gasolina.
- Se o leitor travar por causa da busca da mistura, a viagem perde o trecho até ele voltar, em geral uns 15 s. Na segunda vez, a busca se desliga.
- A última viagem só é gravada no histórico quando a próxima começa. A tela Viagens já a mostra antes disso.
- Viagens gravadas antes das barras continuam com o gráfico em linha.
- A temperatura externa é a que o carro informa. Ela ainda não foi comparada com um termômetro.
- O hodômetro soma só o que o leitor mede. Viagens sem ele precisam ser corrigidas à mão.
- O combustível dos custos é o gasto nas viagens, não o pago na bomba.
- O arquivo de backup não tem senha, e dois celulares no mesmo arquivo apagam o backup um do outro.
