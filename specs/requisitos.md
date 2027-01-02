# Requisitos: app de consumo OBD2 para Android Auto

26 de dezembro de 2026

O app lê o ELM327 da ix35 2020, calcula o consumo e mostra o instantâneo, a média, os litros e os km ao lado do mapa no Android Auto. A primeira etapa é um teste no carro, porque a exibição nesse espaço ainda não está garantida.

## Escopo e decisões

A versão 1 é de uso pessoal, instalada direto no celular Android, com um leitor que pode ser usado em mais de um carro.

| Tema | Decisão |
| --- | --- |
| Tela do carro | Android Auto. CarPlay exige iPhone e fica fora do escopo |
| Exibição | Cartão de mídia agora; widget oficial quando o Google liberar |
| Viagem (trip A) | Por viagem. Encerra após 30 min com o motor desligado |
| Tanque (trip B) | Por tanque. Zera ao registrar abastecimento com tanque cheio (suposição) |
| Total (geral) | Acumula tudo e nunca zera sozinho |
| Combustível | Etanol e gasolina misturados. Usa o percentual informado pelo carro, se houver; senão, estima pelos abastecimentos |
| Conexão | Automática, sem tocar no celular |
| Manutenção | Revisão por km e tempo, desgaste das peças e custos, a partir dos km que o app mede |
| Backup | Como o do WhatsApp: automático, no Google Drive do motorista. O app do Drive envia; o CarDashboard segue sem internet |
| Extras na versão 1 | Histórico de viagens, custo em reais, autonomia restante, manutenção e backup |
| Agentes | Claude Code |
| Celular | Galaxy Z Fold7 com One UI 9 (Android 17) |
| Sensores | Detecção automática. MAF confirmado no Car Scanner; vazão de combustível a verificar |
| Visual | Prioridade para leitura rápida, com o consumo instantâneo do Nissan Versa 2024 como referência |

Ficam fora da versão 1: iPhone, Play Store e leitura de falhas do motor.

### Duas formas de exibir no carro

- **Widget oficial:** em versão de teste, os widgets dividem o cartão com a música e alternam com ela por deslize, com limite de seis. O recurso [ainda pode mudar ou não ser lançado](https://www.androidauthority.com/android-auto-car-widgets-hands-on-setup-3743284/).
- **Cartão de mídia:** o app se apresenta como player e desenha o painel no lugar da capa do álbum. Enquanto aparece, ele ocupa o lugar dos controles da música. É um uso fora da finalidade da categoria de mídia, por isso serve só para instalação pessoal.

## Personas

As três personas são a mesma pessoa em momentos diferentes. Cada uma tem uma tela e um limite de atenção próprios.

### P1. Motorista em movimento

- **Objetivo:** saber se está dirigindo de forma econômica sem perder o mapa de vista.
- **Contexto:** tela da central, com olhadas de até 2 segundos.
- **Frustração:** o Car Scanner mostra os dados, mas não ao lado do mapa nem com um visual agradável.
- **Sucesso:** entende o consumo em uma olhada e nunca precisa digitar.

### P2. Motorista no posto

- **Objetivo:** registrar o abastecimento em menos de 20 segundos.
- **Contexto:** carro parado, celular na mão, muitas vezes com pressa.
- **Frustração:** mistura etanol e gasolina e não sabe quanto cada tanque rendeu.
- **Sucesso:** informa litros, tipo e preço; o app cuida do trip B, da mistura e da autonomia.

### P3. Dono do carro em casa

- **Objetivo:** comparar viagens, tanques e custo por km, e saber quando levar o carro para a revisão.
- **Contexto:** celular, sem pressa.
- **Frustração:** o painel da ix35 não guarda esse histórico.
- **Sucesso:** descobre qual combustível compensa, percebe quando o consumo piora e troca cada peça na hora certa.

## Requisitos funcionais

Cada requisito tem um código fixo, usado nas specs, nos testes e nos commits. Todos são da versão 1, exceto o RF-13, que depende do Google.

### Conexão e coleta

| Código | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-01 | Conectar sozinho ao ELM327 já pareado quando o motorista entra no carro | Dados chegam em até 30 s após a partida, sem abrir o app |
| RF-02 | Reconectar após queda do Bluetooth | Nova tentativa em até 10 s; o trecho sem dados fica marcado na viagem. Uma resposta perdida no meio da leitura não tira km nem litros da viagem |
| RF-03 | Detectar os sensores disponíveis e escolher a melhor fórmula | Detecta sem perguntar ao motorista, testa se o valor muda com o motor e mostra a fórmula em uso no diagnóstico |
| RF-04 | Avisar quando não conseguir conectar | A mensagem sugere fechar o Car Scanner ou conferir o leitor |

### Trips e cálculos

| Código | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-05 | Calcular o consumo instantâneo | Em km/L andando e L/h parado; mostra corte de combustível quando houver |
| RF-06 | Manter média, litros e km para A, B e geral ao mesmo tempo | Média = km totais ÷ litros totais, nunca a média das leituras |
| RF-07 | Encerrar o trip A após 30 min com motor desligado | Parada de 29 min continua a viagem; de 31 min inicia outra. Nos dois casos a leitura volta sozinha, sem abrir o app |
| RF-08 | Zerar o trip B ao registrar tanque cheio | O tanque anterior vai para o histórico antes de zerar |
| RF-09 | Permitir zerar A, B ou geral manualmente | O geral pede confirmação; A e B permitem desfazer |

### Tela do carro

| Código | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-10 | Mostrar o consumo no cartão de mídia do Android Auto | Consumo instantâneo como título e, abaixo, média e km, ou autonomia no Tanque, em texto do Android Auto. Medidor com a marca da média e nome da vista na metade de cima, em tons claros. Ao lado do pausar, um botão troca entre Viagem, Tanque e Total e outro mostra a temperatura externa. Sem linha de tempo, anterior e próxima |
| RF-11 | Mostrar Viagem, Tanque, Total e Externa em abas ao abrir o app na central, cada uma com quatro blocos na mesma linha, sem rolar | Cada aba mostra os números que importam para ela ([detalhes](carro/spec.md)). Tocar em um bloco leva aquela vista para o cartão da tela inicial; os números se atualizam em até 5 s, sem piscar |
| RF-12 | Ligar e desligar o cartão de mídia sem parar a gravação | Ao desligar, os controles da música voltam ao cartão. O pausar da central vale só até a próxima partida; desligar de vez é em Ajustes |
| RF-13 | Oferecer as quatro vistas como widget | Botões próprios trocam de vista quando há espaço; em tamanho pequeno, o toque troca. Aparece ao lado do mapa do Android Auto quando o recurso existir no celular |

### Abastecimento e histórico

| Código | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-14 | Registrar abastecimento: litros, tipo, preço e se encheu o tanque | No máximo 4 campos; pode ser corrigido ou excluído depois |
| RF-15 | Obter a mistura do carro e, em paralelo, estimá-la pelos abastecimentos | Mostra o percentual e a origem (carro, estimativa ou manual); avisa se carro e estimativa diferirem mais de 10 pontos. Se o carro não informar pelas consultas comuns, procura a resposta no motor, com o carro parado e sem mexer no cálculo ([detalhes](mistura/spec.md)) |
| RF-16 | Calibrar o cálculo entre dois tanques cheios | Mostra litros calculados, litros da bomba e a correção proposta |
| RF-17 | Calcular custo por viagem, por tanque e por km | Usa o preço médio do combustível que está no tanque |
| RF-18 | Estimar a autonomia restante | Mostra um valor aproximado e some se faltar tanque cheio de referência |
| RF-19 | Guardar o histórico de viagens com gráficos | Lista por data; cada viagem mostra consumo no tempo, km, litros e custo |
| RF-20 | Configurar o percentual de etanol na gasolina comum e na premium | Vale do próximo abastecimento em diante. Ao mudar de 30% para 32%, abastecimentos, viagens e custos anteriores ficam idênticos |
| RF-21 | Cadastrar mais de um carro, cada um com nome, capacidade do tanque e cilindrada | Trips, abastecimentos, histórico e calibração ficam separados por carro; trocar de carro não altera os dados do outro |
| RF-22 | Registrar conexões e falhas no celular para diagnóstico | O motorista compartilha o registro em Ajustes; nada é enviado sozinho e endereços de Bluetooth não são gravados |
| RF-23 | Mostrar a temperatura externa (PID 46) | Valor atual, mínima, máxima e média da viagem, na central, no widget e no celular. Só informa, sem alerta. Mostra traço quando o carro não informar; a do ar de admissão nunca entra no lugar |

### Manutenção e backup

| Código | Requisito | Critério de aceite |
| --- | --- | --- |
| RF-24 | Registrar serviços: data, hodômetro, se foi revisão, peças com quantidade, preço e nota fiscal opcional, e mão de obra | Uma revisão repetida é lançada em até 1 min, copiando as peças da última. Qualquer serviço pode ser corrigido ou excluído depois ([detalhes](manutencao/spec.md)) |
| RF-25 | Acompanhar o hodômetro, somando os km medidos ao último valor informado | Zerar os trips não muda o hodômetro. Cada serviço do dia o corrige |
| RF-26 | Indicar a próxima revisão por km e por tempo | Vale o que vier primeiro. Mostra quanto falta e a data provável no ritmo dos últimos 60 dias |
| RF-27 | Mostrar o desgaste das peças acompanhadas | Km rodados desde a troca, quanto falta para o limite e quanto durou cada troca anterior |
| RF-28 | Avisar quando a revisão ou uma peça estiver perto do limite | Notificação no celular 1.000 km ou 30 dias antes e outra ao passar, uma vez cada. Nunca com o motor ligado nem na tela do carro |
| RF-29 | Relatório de custos por mês, ano e km rodado, somando combustível e manutenção | O combustível é o gasto nas viagens, igual à tela Viagens. O R$ por km some quando ficaria errado |
| RF-30 | Fazer backup automático no Google Drive e restaurar | Diário, semanal, mensal ou manual. Restaurar em outro celular devolve histórico, manutenção, notas e ajustes. Um arquivo inválido nunca toca nos dados ([detalhes](backup/spec.md)) |

## Regras de cálculo

O app usa a primeira fonte disponível, nesta ordem, e corrige o resultado com a calibração do RF-16.

1. **Vazão de combustível** (PID 5E): valor direto em L/h.
2. **Fluxo de ar, MAF** (PID 10): converte ar em combustível.
3. **Pressão do coletor, MAP** (PIDs 0B, 0C e 0F): estima o ar e depois converte.

```latex
L/h = \frac{MAF \times 3600}{\lambda \times AFR \times \rho} \times k
```

MAF em g/s, λ é a relação comandada (PID 44, ou 1 se não houver), AFR é a proporção ar-combustível da mistura, ρ é a densidade em g/L e k é a calibração.

```latex
MAF = \frac{RPM \times MAP \times V_d \times VE \times 28{,}97}{120 \times 8{,}314 \times T}
```

MAP em kPa, V\_d é a cilindrada em litros, VE é a eficiência volumétrica e T é a temperatura do ar de admissão (PID 0F) em kelvin.

- **Mistura:** o percentual vem do carro (PID 52) quando a leitura for confiável; senão, da média ponderada do que há no tanque. AFR e ρ saem desse percentual. Um valor do carro que não muda após trocar de combustível é descartado. A gasolina brasileira já contém etanol; o padrão inicial é 32% na comum e aditivada e 25% na premium ([regra em vigor desde 1º de agosto de 2026](https://biocombustiveisnews.com.br/e32-por-que-essa-medida-e-tao-importante-para-o-setor-de-biocombustiveis/), temporária). Cada abastecimento grava o percentual vigente no dia, e o app soma os litros de etanol e de gasolina no tanque. Assim, a sobra antiga mantém o percentual com que entrou.
- **Referências iniciais aproximadas:** AFR de 14,7 para gasolina pura e 9,0 para etanol puro.
- **Distância:** soma da velocidade (PID 0D) no tempo, com fator de correção pelo hodômetro.
- **Corte de combustível:** em desaceleração com injeção cortada, o consumo é zero, mesmo com ar passando pelo motor.
- **Falhas de leitura:** intervalos acima de 5 s não são preenchidos com valores inventados. Quando o leitor perde uma resposta, a conta vai da última leitura completa à próxima, se o intervalo for de até 5 s.
- **Autonomia:** litros restantes × média recente. Os litros restantes partem do último tanque cheio.

## Requisitos não funcionais

As metas são propostas iniciais e devem ser revistas após o teste no carro.

| Código | Tema | Meta |
| --- | --- | --- |
| RNF-01 | Precisão | Erro de litros de até 5% contra a bomba após 3 tanques cheios |
| RNF-02 | Atualização | Velocidade e ar lidos ao menos 1 vez por segundo; cartão atualizado a cada 1 a 3 s |
| RNF-03 | Segurança ao dirigir | Em cada vista, no máximo 1 medidor e 4 blocos; nada pisca e nada exige digitação |
| RNF-04 | Legibilidade | Tema escuro, que não ofusca à noite; contraste mínimo de 4,5:1, sem depender só da cor |
| RNF-05 | Só leitura | O app nunca apaga falhas nem envia comandos que alterem o carro. O que ele pode perguntar está em listas fechadas no código |
| RNF-06 | Confiabilidade | Se o app fechar, perde no máximo 10 s de dados |
| RNF-07 | Bateria do carro | Consultas ao carro param em até cerca de 1 min após o motor desligar. Voltam só com sinal de uso: tensão da bateria subindo ou Android Auto ligado |
| RNF-08 | Bateria do celular | Até 5% por hora em uso, sem contar o Android Auto |
| RNF-09 | Privacidade | Sem conta, permissão de internet ou localização de GPS. Os dados só saem do celular no backup que o motorista ligar, enviado pelo app do Google Drive |
| RNF-10 | Testabilidade | Todo o cálculo roda sem carro, com um simulador de ELM327 |
| RNF-11 | Manutenção | O módulo de cálculo não depende do Android; cobertura mínima de 90% |
| RNF-12 | Idioma | Português do Brasil, com km/L, litros e reais |

## SDD e divisão entre agentes

Cada módulo tem uma spec própria e um único agente responsável. Os agentes trabalham em paralelo porque dependem dos contratos, não do código uns dos outros.

```text
ELM327 ou simulador -> obd -> calculo -> trips <-> dados
                                          |
                                        painel
                                          |
                        carro-midia, carro-widget e app
```

ELM327 na ix35 · ou simulador\
obd · conexão e sensores\
calculo · consumo e mistura\
manutencao · revisão, desgaste e custos\
backup · formato do arquivo de backup\
dados · banco local\
trips · A, B, geral e custo\
painel · desenha os gráficos\
carro-midia · cartão de mídia\
carro-widget · widget oficial\
app · telas do celular

O módulo `servico`, fora do desenho, mantém a coleta ativa em segundo plano. O módulo `contratos` guarda os tipos e as interfaces que todos usam. No código, cada módulo do desenho é um pacote: \`nucleo\` reúne contratos, obd, calculo, trips, manutencao e backup, sem depender do Android; \`app\` reúne o resto.

### Arquivos do repositório

- `CLAUDE.md`: regras do projeto, comandos de build e limites de cada agente.
- `specs/requisitos.md`: este documento.
- `specs/<modulo>/spec.md`: o que o módulo faz e quais RF e RNF atende.
- `specs/<modulo>/plan.md`: decisões técnicas.
- `specs/<modulo>/tasks.md`: tarefas pequenas, cada uma com seu teste.

### Ordem de trabalho

| Etapa | Agentes | Entrega | Condição para avançar |
| --- | --- | --- | --- |
| 0. Prova no carro | 1 | App mínimo com imagem falsa no cartão e lista de sensores | O cartão aparece ao lado do mapa na ix35 |
| 1. Contratos | 1 | `contratos` e simulador de ELM327 | Você aprova as interfaces |
| 2. Núcleo | 4 em paralelo | `obd`, `calculo`, `trips` e `dados` | Viagem simulada produz os valores esperados |
| 3. Telas | 4 em paralelo | `painel`, `carro-midia`, `carro-widget` e `app` | Telas funcionam com o simulador |
| 4. Integração | 1 | `servico`, conexão automática e calibração | Uma semana de uso real sem perder viagens |
| 5. Manutenção e backup | 1 | `manutencao`, `backup`, tabelas, telas e avisos | O dono do projeto registra um serviço e restaura um backup |

### Regras para os agentes

1. Nenhuma tarefa começa sem spec aprovada e critério de aceite.
2. Cada agente altera só o próprio módulo, em uma branch e uma worktree separadas.
3. Mudança em `contratos` exige aprovação sua antes de chegar aos outros módulos.
4. Todo teste cita o código do requisito que verifica.
5. Um agente revisor, que não escreveu o código, compara a entrega com a spec.

## Riscos e perguntas em aberto

O maior risco é o cartão de mídia não funcionar como esperado. Por isso ele é testado antes de qualquer outro código.

| Risco | Impacto | Resposta |
| --- | --- | --- |
| Android Auto não exibe o cartão sem áudio tocando ou limita a troca de imagens | Sem painel ao lado do mapa | Testar na etapa 0; alternativa é aguardar o widget |
| O cartão tira os controles da música | Incômodo no uso diário | RF-12 liga e desliga o cartão |
| O widget oficial muda ou não é lançado | RF-13 não é entregue | Manter o widget isolado em seu módulo |
| O leitor é um clone lento ou não aceita certos comandos | Dados falhos ou atrasados | Medir na etapa 0; trocar o leitor se necessário |
| O Android encerra a coleta em segundo plano | Viagens incompletas | Serviço em primeiro plano e teste no seu celular |

### Perguntas em aberto

- [ ] A ix35 informa vazão de combustível (PID 5E) ou o Car Scanner calcula o total pelo MAF? A etapa 0 responde.
- [ ] Como é a barra de consumo do Versa 2024? Uma foto do painel define os detalhes.
- [ ] O trip B deve zerar também em abastecimento parcial?
- [ ] O leitor consegue ler o chassi (VIN) para reconhecer o carro sozinho?

## Fontes

- [Android Authority: widgets no Android Auto](https://www.androidauthority.com/android-auto-car-widgets-hands-on-setup-3743284/)
