# Manutenção

Local no repositório: `specs/manutencao/spec.md`

Atende RF-24 a RF-29, RF-21 e RNF-04, para a persona P3 (dono do carro em casa). Desenho aprovado em 31/12/2026, em oito telas.

A aba **Manutenção** do celular tem três seções: **Revisão**, **Serviços** e **Custos**. As regras ficam em `nucleo/manutencao`, com testes em `ManutencaoTest.kt`. As tabelas ficam em `app/dados`, e os avisos, em `app/servico`.

## Primeiro uso

A aba pede três coisas antes de mostrar qualquer conta:

- o hodômetro de agora;
- o intervalo da revisão em km, em meses ou nos dois;
- se o motorista lembrar, a data e o hodômetro da última revisão.

Com a última revisão, o app cria um serviço sem peças nem valores, que pode ser completado depois. Sem ela, a contagem começa no dia do cadastro. O app não sugere intervalo: o certo está no manual do carro.

## Hodômetro (RF-25)

- Hodômetro = último valor informado + km medidos desde então. Usa o contador que nenhum botão zera.
- Um serviço com a data de hoje também informa o hodômetro, a não ser que o valor caiba nas viagens de hoje: a oficina pode ter anotado antes delas. Um serviço antigo não mexe nele.
- Viagens sem o leitor não são medidas. Para corrigir, o motorista toca no hodômetro, no alto da aba.
- Ao registrar um serviço antigo, o app sugere o hodômetro daquele dia. Depois do último valor informado, desconta as viagens feitas desde então. Antes dele, estima em linha reta entre os valores conhecidos. Sem base para estimar, deixa em branco.

## Registrar um serviço (RF-24)

| Campo | Regra |
| --- | --- |
| Tipo | Revisão ou outro serviço. A revisão recomeça a contagem da próxima |
| Data | Hoje, se não mudar. Nunca no futuro |
| Hodômetro | Vem calculado; o motorista confere |
| Peças | Nenhuma ou várias, cada uma com nome, quantidade e preço unitário |
| Nota fiscal | Opcional, por peça: foto ou PDF de até 20 MB. A mesma nota pode servir às outras peças do serviço |
| Mão de obra | Opcional |

- Um serviço precisa ter ao menos uma peça, mão de obra ou ser uma revisão.
- **Copiar da última revisão** traz peças, quantidades, preços e limites. A nota não é copiada.
- Escolher uma peça já usada traz o último preço, a quantidade e os limites.
- O app pede para conferir, sem impedir, um hodômetro fora de ordem em relação aos outros serviços ou mais de 2.000 km acima do calculado.
- O que está sendo preenchido sobrevive ao fechamento do app.
- Qualquer serviço pode ser corrigido ou excluído depois. Todas as contas são refeitas.
- As fotos são reduzidas para no máximo 2.400 pixels no lado maior. Uma nota sem uso é apagada do celular.

## Próxima revisão (RF-26)

- Conta a partir da revisão mais recente. Se o motorista não informou a última, a contagem começa no cadastro, e uma revisão mais antiga registrada depois não muda isso.
- Vence no que vier primeiro: km ou tempo.
- O ritmo é a média de km por dia nos últimos 60 dias. Precisa de ao menos 7 dias de dados e 1 km por dia. Sem ritmo, não há data provável para os km.

| Situação | Quando | Destaque |
| --- | --- | --- |
| Em dia | Faltam mais de 1.000 km e mais de 30 dias | azul |
| Perto | Faltam 1.000 km ou 30 dias, ou menos | laranja, "Perto da hora" |
| Passou | Um dos limites foi atingido | coral, "Passou da hora" |

Em limites curtos, a margem é no máximo metade do limite: uma troca a cada 1.500 km avisa 750 km antes.

## Desgaste das peças (RF-27)

- Entram as peças marcadas com **Acompanhar o desgaste**. O limite é opcional: sem ele, o app só mostra os km rodados.
- A peça em uso é a do serviço mais recente com aquele nome. Maiúsculas e acentos não fazem diferença.
- Km rodados = hodômetro de agora − hodômetro do serviço.
- Registrar a mesma peça de novo encerra a anterior. Se a nova não for acompanhada, a peça sai da lista.
- A lista começa pela mais perto do limite. As sem limite ficam no fim.
- O detalhe mostra quantos km e meses durou cada troca anterior, e a média.

## Avisos (RF-28)

- O app confere os prazos quando a viagem termina e, com o carro parado, algumas vezes por dia entre 8h e 21h.
- Uma notificação por carro reúne tudo que está perto ou passou.
- Cada item avisa uma vez ao ficar perto e outra ao passar. Trocar a peça, fazer a revisão ou aumentar o limite recomeça.
- Nunca avisa com o motor ligado, na tela do carro ou para o carro da simulação.
- A aba Manutenção ganha um ponto laranja enquanto houver algo perto ou vencido.
- Sem permissão de notificação, a aba diz isso e oferece ligar.

## Custos (RF-29)

- **Combustível** é o que as viagens gastaram, o mesmo número da tela Viagens, no dia em que a viagem começou. Não é o valor pago na bomba.
- **Manutenção** é peças mais mão de obra, na data do serviço.
- **R$ por km** = combustível ÷ km rodados com preço conhecido + manutenção ÷ km rodados.
- **Mês:** meses de um ano, com setas para trocar. **Ano:** todos. **Km rodado:** faixas de 10.000 km do hodômetro.
- Tocar em uma linha mostra o combustível e cada serviço.

O R$ por km não aparece quando ficaria errado:

| Período | Texto no lugar |
| --- | --- |
| Sem km medidos | só manutenção |
| Com serviço de antes da primeira viagem medida | combustível desde essa data |
| Sem nenhum abastecimento registrado | sem preço do combustível |

O resumo das seções Ano e Km rodado soma só o que aconteceu desde a primeira viagem medida, para gasto e km falarem do mesmo período.

## Vários carros (RF-21)

Hodômetro, plano, serviços, peças e avisos são separados por carro. Excluir o carro apaga tudo isso, inclusive as notas.

## Fora do escopo

- Qualquer coisa de manutenção na tela do carro.
- Ler ou apagar falhas do motor.
- Tabela pronta de intervalos por modelo.
