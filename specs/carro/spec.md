# Tela do carro: cartão, abas e widget

Local no repositório: `specs/carro/spec.md`

Atende RF-10 a RF-13, RF-23, RNF-03 e RNF-04, para a persona P1 (motorista dirigindo). Desenho aprovado em 31/12/2026: cartão 1A, widget 1B e abas 2A.

São quatro vistas: **Viagem** (trip A), **Tanque** (trip B), **Total** (geral) e **Ar**. Os textos saem de `app/painel/Vistas.kt` e os desenhos, de `app/painel/Desenho.kt`. O cartão e o widget mostram a mesma vista.

## Cartão da tela inicial (RF-10)

O Android Auto escurece a imagem, corta as laterais e escreve na metade de baixo. Por isso, os números vão no texto dele.

| Vista | Título | Texto |
| --- | --- | --- |
| Viagem e Total | Consumo agora | média e km |
| Tanque | Consumo agora | autonomia e média; sem autonomia, média e km |
| Ar | Ar a 41 °C | máxima da viagem |

- A imagem traz só o medidor, com a marca da média, e o nome da vista.
- O primeiro botão mostra o ícone do trip atual e passa para o próximo. Na vista Ar, volta ao último trip.
- O segundo botão mostra a temperatura e, tocado de novo, volta ao trip.

## App aberto (RF-11)

| Aba | Bloco 1 | Bloco 2 | Bloco 3 | Bloco 4 |
| --- | --- | --- | --- | --- |
| Viagem | consumo agora, com medidor | média | km | autonomia e litros gastos |
| Tanque | autonomia, com nível do tanque | média | km | litros gastos |
| Total | média | km | litros gastos | R$ por km |
| Ar | temperatura agora, com medidor | mínima | máxima | média |

- Nome, número e unidade ficam dentro do bloco. O texto embaixo, do Android Auto, dá o contexto: "acima da média", "31 de 58 L".
- "Acima" e "abaixo da média" usam a mesma margem de 5% das viagens (RF-19).
- Sem autonomia, o bloco diz o que falta: a capacidade do tanque ou um tanque cheio.
- O R$ por km divide o custo pelos km rodados desde que o app conhece o preço.
- Um bloco só é redesenhado quando algum texto muda, no máximo a cada 5 s.

## Widget (RF-13)

- Um número grande, um medidor e até três valores da vista atual.
- Quatro botões trocam de vista quando cada um tem pelo menos 48 dp e o widget tem ao menos 220 dp de altura. Em tamanho menor, tocar passa para a próxima vista.
- Sempre escuro, porque o tema claro do celular ofuscaria à noite no carro.

## Temperatura do ar (RF-23)

- Vem do PID 0F, já lido para calcular o consumo. Nenhum comando novo vai para o carro.
- Mínima, máxima e média são da viagem atual e só contam com o motor ligado. A média é no tempo. Abastecer, corrigir ou zerar não mexe nelas.
- A escala do medidor vai de 0 a 80 °C. Não há faixa de alerta.
- O teste de sensores também procura a temperatura externa (PID 46), que nem todo carro informa.
