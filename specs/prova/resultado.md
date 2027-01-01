# Resultado da etapa 0

## Sensores, 27/12/2026, ix35, leitor ELM327 v2.1

- Conexão por Bluetooth clássico funcionou.
- Fórmula escolhida: **MAP**. A ix35 não informa MAF (0110) nem vazão (015E).
- Etanol: **ausente** (0151, 0152 e 220052). A mistura vem dos abastecimentos.
- Nível do tanque (012F): ausente. A autonomia depende de um tanque cheio registrado.
- Utilizáveis: 0103, 0104, 0106, 0107, 010B, 010C, 010D, 010F, 0111 e 0144, com 100% de respostas.
- Cada consulta leva cerca de 0,125 s. O ciclo do app, com 5 consultas, leva cerca de 0,6 s.

Marcha lenta: cerca de 900 rpm, 31 kPa e 40 °C. A fórmula MAP dá 1,6 L/h com gasolina E32, valor que pode estar alto: a eficiência volumétrica fixa de 0,85 tende a superestimar com pouca carga. Conferir com a bomba (RF-16) antes de mudar a fórmula.

## Sensores, 1º/1/2027, ix35

- **Temperatura externa (0146): utilizável.** Deu 30 °C nas 36 leituras, com o ar de admissão (010F) em 43 e 44 °C. Falta ver se o valor muda com o tempo lá fora.
- Distância desde que as falhas foram apagadas (0131): utilizável, mas dois módulos respondem, com 46.787 e 45.536 km, em ordem que varia. Para conferir o hodômetro (RF-25), o app teria de seguir sempre o mesmo módulo. Por enquanto, só o teste lê.
- Hodômetro (01A6): ausente.
- O relatório trouxe a fórmula "Nenhuma", porque o 010B deixou de responder 2 vezes em 36, nos primeiros 10 s, e ficou com 94%, abaixo do mínimo de 95%. O 0103 falhou igual. O cálculo do consumo não usa essa classificação: escolhe a fórmula a cada leitura.

## Cartão, 27/12/2026

- PA-01 e PA-02: pelas fotos do dono do projeto, o app abre na central e aparece ao lado do mapa.
- O layout com painel quadrado e com linha de tempo foi reprovado: parecia app de áudio, com botões sobre os dados.
- Novo layout aprovado em mockup (proposta B). O botão de pausar é do Android Auto e não pode ser removido.
- PA-03, PA-05 e PA-06: a testar. PA-04 mudou: a troca de trip é feita na lista (RF-11).
- Layout B aprovado na tela inicial. O Android Auto reduz a imagem do cartão a cerca de um terço da força, o que apaga as cores; os textos não são afetados. Por isso o cartão usa tons claros próprios.
- A tela de reprodução em tamanho cheio foi reprovada: a imagem é pequena. As abas com blocos (RF-11) são a alternativa dentro da categoria de mídia; a testar, inclusive se piscam ao atualizar.
- As abas funcionam na central, que mostra quatro blocos por linha. Um quinto bloco exige rolar a tela e foi reprovado.

## Travamento na retomada, 29/12/2026

Relato do dono do projeto: o app às vezes trava ao continuar uma medição dentro do intervalo de 30 minutos.

Reproduzido no simulador (`CicloColetaTest`):

- O serviço parava 10 minutos depois de começar a esperar, mas a viagem continua aberta por 30. Depois disso, a leitura dependia de abrir o app ou de um novo aviso do Bluetooth ou do Android Auto.
- A volta do motor era percebida só pela tensão (13,2 V ou subida de 0,5 V). Com um alternador que carrega pouco, o app ficava em "Motor desligado" com o carro andando.

Corrigidos por leitura do código, sem reprodução: conexão Bluetooth sem prazo, parada do serviço junto com um novo início e pausa do cartão que valia para as viagens seguintes.

Falta confirmar no carro. O registro do RF-22 mostra o que aconteceu se o problema voltar.
