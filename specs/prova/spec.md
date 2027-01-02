# Etapa 0: prova no carro

Local no repositório: `specs/prova/spec.md`

## Objetivo

Responder, na ix35 real, a duas perguntas antes de construir o app:

1. O Android Auto mostra e atualiza uma imagem nossa no cartão ao lado do mapa?
2. Quais sensores a ix35 informa, e com que velocidade?

O teste usa o próprio app: os modos do cartão ficam em Ajustes, e o relatório, em Ajustes > Sensores do carro.

## Fora do escopo

Trips, banco de dados, mistura, custo, conexão automática e acabamento visual.

## Parte A: cartão de mídia

O app se declara como app de mídia do Android Auto e publica uma sessão com um bitmap no lugar da capa do álbum.

### Painel de teste

- Barra horizontal de 0 a 20 km/L com o valor instantâneo.
- Marca da média sobre a barra.
- Número grande do consumo instantâneo.
- Linha inferior: média, litros e km.
- Etiqueta do trip: A, B ou GERAL.
- Contador de atualizações no canto, só para o teste.

Os valores são simulados. O layout segue a preferência por leitura rápida e será refinado com uma foto do painel do Versa 2024.

### Modos a comparar

| Modo | Comportamento |
| --- | --- |
| M1 | Sessão em estado "tocando", sem áudio e sem pedir foco de áudio |
| M2 | Como M1, com faixa silenciosa, sem pedir foco de áudio |
| M3 | Como M2, pedindo foco de áudio. Pode pausar a música |

O modo e o intervalo de atualização (1, 2, 3 ou 5 s) são escolhidos na tela do celular.

### Critérios de aceite

- **PA-01:** o app aparece na lista de apps do Android Auto.
- **PA-02:** o painel aparece no cartão ao lado do mapa.
- **PA-03:** a imagem é atualizada por 10 min sem travar nem piscar. Registrar o menor intervalo estável.
- **PA-04:** a lista do app na central troca entre A, B e geral em até 1 s.
- **PA-05:** registrar o que acontece com o Spotify, ou outro player, tocando em cada modo: continua, pausa ou toma o cartão.
- **PA-06:** ao desligar o modo no celular, o cartão volta para a música.

## Parte B: sensores

Uma tela no celular conecta ao ELM327 pareado e gera um relatório.

### Sequência

1. Conectar por Bluetooth clássico (SPP). Se falhar, informar o erro e se o aparelho anuncia BLE.
2. Inicializar: `ATZ`, `ATE0`, `ATL0`, `ATS0`, `ATSP0`. Registrar `ATI` e `ATDPN`.
3. Consultar `0100`, `0120`, `0140` e assim por diante, até `01A0`, enquanto o carro declarar o grupo seguinte.
4. Ler os PIDs de interesse por 60 s e gravar o valor bruto, o convertido e a latência.

### PIDs de interesse

| PID | Dado | Uso |
| --- | --- | --- |
| 03 | Estado da injeção | Corte de combustível |
| 04 | Carga do motor | Apoio |
| 06, 07 | Correções de combustível | Calibração |
| 0B | MAP | Fórmula 3 |
| 0C | RPM | Motor ligado e fórmula 3 |
| 0D | Velocidade | Distância |
| 0F | Temperatura do ar de admissão | Fórmula 3 |
| 10 | MAF | Fórmula 2 |
| 11 | Borboleta | Corte de combustível |
| 2F | Nível do tanque | Autonomia |
| 44 | Relação ar-combustível comandada | Fórmula 2 |
| 46 | Temperatura externa | Vista Externa (RF-23) |
| 51, 52 | Tipo de combustível e % de etanol | Mistura |
| 5E | Vazão de combustível | Fórmula 1 |
| 31, A6 | Distância desde que as falhas foram apagadas e hodômetro | Só no teste, para saber se o app pode conferir o hodômetro sozinho (RF-25) |

### Detecção automática

Um sensor só é considerado **utilizável** se:

- o carro declara o PID como disponível;
- responde a pelo menos 95% das consultas;
- o valor é plausível e, no caso de MAF, MAP e vazão, muda ao acelerar.

O Car Scanner mostrar o total de combustível não prova que existe o PID 5E, porque ele pode calcular o total pelo MAF. Se os dois existirem, gravar ambos e mostrar a diferença.

### Percentual de etanol

O app procura a mistura no carro antes de depender dos abastecimentos, nesta ordem:

1. `0152`: percentual de etanol padrão do OBD2.
2. `220052`: a mesma informação no modo de leitura do fabricante (modo 22). Consultar só com o carro parado. Resposta negativa ou `NO DATA` significa ausente.
3. Abastecimentos informados pelo motorista, a partir da etapa 2.

Sem resposta nas duas primeiras, o app também procura a mistura entre outras perguntas de leitura ao motor ([busca da mistura](../mistura/spec.md)).

O PID 51 informa só o tipo de combustível, não a proporção. As correções 06 e 07 são gravadas para análise, mas não viram percentual: a central pode já ter absorvido a mistura no próprio aprendizado, e falhas do motor também as alteram.

Um valor lido do carro começa como **a confirmar**. Só vira confiável se acompanhar a mudança depois de um abastecimento com outro combustível. Valor fixo em 0% ou 100% não é aceito sem essa confirmação.

O etanol já presente na gasolina (RF-20) entra a partir da etapa 2. Na etapa 0, o relatório só registra o que o carro informa.

### Critérios de aceite

- **PB-06:** o relatório mostra o percentual de etanol lido, a consulta que respondeu e o estado: ausente, a confirmar ou confiável.
- **PB-01:** o relatório lista cada PID como utilizável, declarado sem valor ou ausente.
- **PB-02:** o relatório indica a fórmula recomendada: vazão, MAF ou MAP.
- **PB-03:** o relatório mostra a taxa de leitura por segundo com RPM, velocidade e MAF juntos.
- **PB-04:** a gravação pode ser compartilhada em arquivo e servirá de base para o simulador.
- **PB-05:** um teste automático prova que o modo `04` e comandos fora da lista são bloqueados.

## Segurança

Faça os testes com o carro parado, em local ventilado. Para os testes em movimento, um passageiro opera o celular e observa a tela.

## Decisão ao final

| Resultado | Próximo passo |
| --- | --- |
| M1 ou M2 funciona e a música continua | Seguir com o cartão de mídia |
| Só M3 funciona | Decidir se vale perder a música enquanto o painel aparece |
| Nenhum modo funciona | Priorizar o widget oficial e o app no celular |
| Menos de 1 leitura por segundo | Testar outro leitor antes da etapa 1 |
