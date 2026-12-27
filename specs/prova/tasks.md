# Tarefas da etapa 0

Local no repositório: `specs/prova/tasks.md`

**Situação:** o código de T01 a T11 e da T16 está no app completo (`nucleo/obd`, `app/carro` e `app/telas/TelaSensores.kt`), sem o módulo `:prova`. As caixas marcadas têm teste automático. As outras esperam teste no DHU ou no carro.

As trilhas A e B podiam ser feitas por dois agentes em paralelo depois da T01.

## Base

- [ ] **T01** Criar o projeto com o módulo `:prova`, uma tela Compose com as abas "Cartão" e "Sensores" e as permissões de Bluetooth, notificação e serviço em primeiro plano. Verificação: `./gradlew assembleDebug test lint`.

## Trilha A: cartão (pacote `cartao`)

- [ ] **T02** Desenhar o painel de teste em bitmap quadrado, nos temas claro e escuro. Teste: valores 0, 10, 20 e acima da escala não saem da imagem.
- [ ] **T03** Declarar o app de mídia para Android Auto e publicar a sessão com o bitmap. Verificação: PA-01 no emulador Desktop Head Unit (DHU).
- [ ] **T04** Implementar os modos M1, M2 e M3 e o intervalo de atualização. Teste: M1 e M2 nunca pedem foco de áudio.
- [ ] **T05** Trocar de trip pela lista do app na central e desligar o cartão pelo celular. Verificação: PA-04 e PA-06 no DHU.

## Trilha B: sensores (pacote `sensores`)

- [x] **T06** Criar a lista de comandos permitidos. Teste: PB-05.
- [x] **T07** Interpretar respostas do ELM327. Testes: resposta normal, `NO DATA`, `SEARCHING...`, `STOPPED`, eco, resposta de mais de um módulo e texto cortado.
- [x] **T08** Converter os PIDs da spec. Teste: ao menos um valor conhecido por PID.
- [ ] **T09** Conectar por SPP, com tempo limite e mensagem de erro clara.
- [x] **T10** Classificar os sensores e recomendar a fórmula. Testes: PB-01 e PB-02 com respostas simuladas.
- [x] **T16** Procurar o percentual de etanol por `0152` e `220052`. Testes: PB-06 com valor válido, `NO DATA`, resposta negativa `7F 22` e valor fixo em 0%.
- [ ] **T11** Gravar 60 s em CSV e compartilhar o relatório. Verificação: PB-03 e PB-04.

## No carro (só o dono do projeto marca)

- [ ] **T12** Ativar o modo desenvolvedor do Android Auto e permitir fontes desconhecidas.
- [ ] **T13** Fechar o Car Scanner, rodar a trilha B em marcha lenta e acelerar levemente parado.
- [ ] **T17** Anotar o percentual de etanol antes e depois de abastecer com outro combustível, após rodar cerca de 10 km.
- [ ] **T14** Testar M1, M2 e M3 com o mapa aberto, com e sem música.
- [ ] **T15** Anotar os resultados em `specs/prova/resultado.md` e escolher o próximo passo pela tabela da spec.
