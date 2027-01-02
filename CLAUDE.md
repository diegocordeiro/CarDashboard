# Consumo OBD2 para Android Auto

App Android pessoal que lê um ELM327 Bluetooth em uma Hyundai ix35 2020, calcula o consumo e mostra o resultado ao lado do mapa no Android Auto.

## Fonte da verdade

1. `specs/requisitos.md`: requisitos RF e RNF.
2. `specs/<modulo>/spec.md`: o que o módulo faz.
3. `specs/<modulo>/tasks.md`: tarefas e testes.

Se o código e a spec divergirem, pare e pergunte. Não mude a spec para combinar com o código.

## Ambiente

- Kotlin e só a API nativa do Android: Views, SQLite, MediaBrowserService e RemoteViews. Não adicione bibliotecas sem aprovação do dono do projeto.
- Celular de teste: Galaxy Z Fold7, One UI 9, Android 17. `minSdk` 34.
- Instalação direta por APK. Não há publicação na Play Store.

## Módulos

Cada pacote tem um único agente responsável por vez.

| Pacote | Responsabilidade | Pode depender de |
| --- | --- | --- |
| `nucleo/contratos` | Tipos compartilhados | nada |
| `nucleo/obd` | Comandos, respostas, sensores, simulador | `contratos` |
| `nucleo/calculo` | Vazão, mistura, tanque | `contratos` |
| `nucleo/trips` | A, B, geral, custo, autonomia, calibração | `contratos`, `calculo` |
| `nucleo/manutencao` | Hodômetro, revisão, desgaste, avisos e custos | `contratos` |
| `nucleo/backup` | Formato do arquivo de backup | nada |
| `app/dados` | SQLite, configurações e notas fiscais | `nucleo` |
| `app/servico` | Bluetooth, coleta em segundo plano, avisos e backup | `nucleo`, `dados`, `Central` |
| `app/painel` | Desenho do painel em bitmap | `nucleo` |
| `app/carro` | Cartão de mídia e widget | `painel`, `Central` |
| `app/telas` | Telas do celular | todos |

`nucleo` nunca importa classes do Android. `Central.kt` liga coleta, dados e telas; mudanças nela têm o mesmo cuidado de `contratos`.

## Comandos

- Tudo: `./gradlew test assembleDebug assembleRelease lint`
- Só o núcleo: `./gradlew :nucleo:test`
- Instalar a versão de desenvolvimento, separada da real: `./gradlew installDebug`

## Regras invioláveis

- **O carro é só leitura.** Envie apenas comandos `AT` da lista permitida e consultas OBD dos modos `01` e `09`. As únicas exceções, sempre com o carro parado, são a leitura `220052` (percentual de etanol) e as perguntas de leitura ao motor listadas em `PerguntasMotor.kt` (modos `21` e `22`, aprovadas em 2/1/2027; [spec](specs/mistura/spec.md)). Aumentar essa lista exige aprovação do dono do projeto. Nunca envie o modo `04` (apaga falhas) nem comandos de escrita. O bloqueio fica no código, com teste.
- Não peça permissão de internet nem de localização. O backup sai só pelo arquivo que o motorista escolheu (RF-30).
- Restaurar um backup exige conferir o arquivo inteiro e guardar antes uma cópia dos dados atuais.
- Não invente dados. Um intervalo sem leitura maior que 5 s é registrado como falha.
- Média = km totais / litros totais. Nunca use a média das leituras instantâneas.
- O percentual de etanol na gasolina é configurável (RF-20). Cada abastecimento grava uma cópia do valor vigente. Mudar o ajuste nunca recalcula abastecimentos, viagens ou o que já está no tanque.
- O nome do carro, o tanque e o motor vêm do cadastro (RF-21). Não fixe valores da ix35 no código.
- Dados simulados ficam no carro "Simulação", nunca em um carro real.
- Não troque o `applicationId`, a chave de assinatura nem `app/assinatura.sha256`: isso impede a atualização e o motorista perde o histórico. Nunca grave chaves ou senhas no repositório.
- Mudança nas tabelas exige aumentar a versão do banco e migrar os dados em `onUpgrade`, com teste. Nunca apague tabelas para recriar.
- Nenhum elemento pisca na tela do carro. Em cada vista, no máximo 1 medidor e 4 blocos.

## Fluxo dos agentes

1. Leia a spec do módulo e a tarefa antes de escrever código.
2. Escreva primeiro o teste, citando o requisito no nome. Exemplo: `RF07 parada de 29 min continua a viagem`.
3. Altere só o seu pacote, em branch e worktree próprias: `<pacote>/<tarefa>`.
4. Mudança em `contratos` ou em `Central.kt` exige aprovação do dono do projeto.
5. A tarefa termina com build, testes e lint passando.
6. Outro agente revisa a entrega contra a spec antes do merge.
7. Só o dono do projeto marca como concluído um teste feito no carro.

## Estilo

- Nomes de domínio em português sem acento; termos da plataforma em inglês.
- Unidade no nome da variável: `consumoKmL`, `vazaoLh`, `mafGs`.
- Commits: `RF-05: calcula consumo instantaneo por MAF`.
