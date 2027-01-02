# Busca da mistura no motor

Local no repositório: `specs/mistura/spec.md`

Atende RF-15 e RNF-05. Aprovada pelo dono do projeto em 2/1/2027, com a exceção à regra de só leitura descrita abaixo.

## Problema

A ix35 não informa o etanol pelas consultas comuns (`0151`, `0152` e `220052`). A central do motor calcula a mistura pela sonda lambda, e o scanner da oficina lê esse número por um comando do fabricante. O comando da ix35 não está publicado.

O app tenta descobrir: faz ao motor as perguntas de leitura que donos de Hyundai e Kia já publicaram, guarda as respostas junto da mistura estimada e, depois de 2 ou 3 abastecimentos com combustíveis diferentes, o número que acompanhar as trocas deve ser a mistura.

**Nesta versão, nenhuma resposta entra no cálculo.** O app só pergunta e guarda. Usar o número fica para outra versão, depois de identificado.

## O que pode ser perguntado

- A lista é fechada e fica em `PerguntasMotor.kt`: 66 perguntas dos modos 21 e 22, tiradas das 45 listas públicas de Hyundai e Kia do projeto [OBDb](https://github.com/OBDb), mais 5 consultas comuns que ajudam a interpretar as respostas.
- Os modos 21 e 22 só leem dados. Nenhum outro modo do fabricante é permitido: sessão de diagnóstico (10), senha (27), testes (2F, 30, 31), gravação (2E, 3B, 34) e reinício (11) continuam bloqueados, com teste.
- As perguntas vão só para o motor (`ATSH7E0`). O endereço padrão (`ATSH7DF`) volta antes de qualquer leitura normal.

## Quando perguntar

Uma pergunta por vez, entre duas leituras normais, e só quando tudo isto vale:

- o carro está parado há pelo menos 3 leituras, e a velocidade, conferida de novo logo antes da pergunta, é zero;
- as últimas 10 leituras vieram completas;
- a rede do carro é CAN de 11 bits (`ATDPN` 6 ou 8), a única em que esses endereços valem;
- a chave **Buscar a mistura no carro**, em Ajustes, está ligada. Ela já vem ligada.

Uma **rodada** passa por todas as perguntas, continuando de uma parada para a outra e de uma viagem para a outra. Depois de cada rodada, a busca descansa 20 min. As duas primeiras rodadas perguntam tudo; as seguintes, só o que o motor já respondeu.

## Quando desistir

O consumo vale mais que a busca. A leitura normal seguinte diz se a pergunta fez mal ao leitor:

| O que acontece | O que o app faz |
| --- | --- |
| O leitor não termina a resposta em 1,5 s | Interrompe, não repete essa pergunta e para a busca até a próxima conexão |
| 3 leituras normais vêm incompletas logo depois de uma pergunta | Para a busca até a próxima conexão |
| O leitor recusa o endereço do motor, não confirma a volta ao endereço padrão ou não sabe dizer a rede | Falha |
| A conexão cai durante uma pergunta ou até 30 s depois | Falha |
| O carro se cala durante uma pergunta ou até 30 s depois | Reinicia o leitor. Quando as leituras voltam, pergunta há quanto tempo o motor está ligado (`011F`). Se ele não foi desligado, quem parou foi o leitor: falha |
| O carro se cala 3 vezes sem nenhuma pergunta que dê certo no meio | Desliga a busca neste carro |
| A rede do carro é outra, ou o motor não responde a nada nas duas primeiras rodadas | Desliga a busca neste carro |

Uma **falha** faz a busca esperar 1 h, sem repetir a pergunta que estava em curso. Na segunda falha, a busca se desliga neste carro.

- Se o carro não responder a `011F`, vale o tempo: se as leituras voltam em até 15 s, foi o leitor; depois disso, a ignição.
- Fechar o app, trocar de carro, desligar a chave ou testar os sensores no meio de uma pergunta não conta como falha.
- Desligar e ligar a chave em Ajustes recomeça a busca, sem apagar o que já foi guardado.

**Limite conhecido:** a norma da tomada OBD2 pede energia permanente. Em um carro que corta a energia da tomada junto com a ignição, desligar o motor durante as perguntas parece uma queda do leitor. Na segunda vez a busca se desliga, e o consumo não muda.

## O que é guardado

Um arquivo por carro, no próprio celular, com até 2 MB: hora, rodada, pergunta, rotação, pressão do coletor, temperatura do ar e resposta. Cada rodada começa com a mistura estimada, os litros no tanque e os km. O backup não leva esse arquivo. Restaurar um backup apaga as respostas, e o app avisa antes. Excluir o carro apaga as dele.

Em **Ajustes > Sensores do carro**, o cartão **Busca da mistura** diz em que ponto ela está e tem o botão **Enviar as respostas**. O arquivo enviado leva também os abastecimentos registrados, sem os preços.

## Critérios de aceite

- **BM-01:** com as mesmas leituras, km, litros, médias e autonomia são idênticos com a busca ligada, desligada ou falhando.
- **BM-02:** nenhuma pergunta fora da lista chega ao carro, e nenhuma da lista com o carro andando.
- **BM-03:** a busca nunca deixa o app mais de 5 s sem uma leitura que sirva para a conta do consumo, a não ser nas falhas, que são no máximo 2.
- **BM-04:** com um leitor que recusa, trava, demora a voltar ou perde respostas, a busca para sozinha e a leitura do consumo continua.
- **BM-05:** a busca continua de onde parou depois de fechar o app.

## Próximo passo

Quando um número acompanhar as trocas de combustível, ele entra pelo caminho que já existe no RF-15: começa como **a confirmar** e só vira a mistura do cálculo depois de acompanhar mais uma troca.
