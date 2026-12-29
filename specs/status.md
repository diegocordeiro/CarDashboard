# Situação dos requisitos

- **Testado:** há teste automático da regra.
- **No carro:** o código existe, mas só o teste real confirma.

| Requisito | Código | Situação |
| --- | --- | --- |
| RF-01, RF-02 Conexão automática e reconexão | `app/servico` | No carro |
| RF-03 Detecção de sensores | `nucleo/obd`, `nucleo/calculo` | Testado; confirmar no carro |
| RF-04 Aviso de falha | `app/servico` | No carro |
| RF-05 a RF-09 Consumo e trips | `nucleo/calculo`, `nucleo/trips` | Testado |
| RF-10 a RF-12 Cartão de mídia | `app/carro` | No carro |
| RF-13 Widget | `app/carro` | No celular; no carro quando o Android Auto liberar |
| RF-14 Abastecimento | `nucleo/trips`, `app/telas` | Regra testada. Só o último pode ser corrigido ou excluído |
| RF-15 a RF-18 Mistura, calibração, custo e autonomia | `nucleo` | Testado |
| RF-19 Histórico | `app/dados`, `app/telas` | No celular |
| RF-20 Etanol na gasolina | `nucleo/calculo`, `app/dados` | Testado |
| RF-21 Vários carros | `nucleo/trips`, `app/dados` | Regra testada |
| RNF-01, 02, 07, 08 Precisão, ritmo e bateria | | Medir no carro |
| RNF-05 Só leitura | `nucleo/obd/PoliticaComandos.kt` | Testado |
| Retomada depois de uma pausa (RF-07) | `nucleo/obd/CicloColeta.kt` | Testado no simulador; confirmar no carro |
| RF-22 Registro de diagnóstico | `app/servico/Diario.kt` | A confirmar no celular |

## Limites conhecidos

- Só Bluetooth clássico. Leitores BLE não funcionam.
- O custo começa a contar depois do primeiro abastecimento registrado, quando o app conhece o preço.
- O etanol do posto tem um pouco de água, que a fórmula ignora. Um tanque só de etanol pode pedir calibração diferente de um só de gasolina.
- A última viagem entra no histórico quando a próxima começa.
- Os dados ficam só no celular, sem backup.
