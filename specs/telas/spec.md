# Telas do celular: Viagens

Local no repositório: `specs/telas/spec.md`

Atende RF-14, RF-17, RF-19 e RNF-04, para a persona P3 (dono do carro em casa). Desenho aprovado em 31/12/2026: lista em cartões e nova aba Tanques.

A tela tem duas abas, **Viagens** e **Tanques**. As regras ficam em `nucleo/trips/Historico.kt`, com testes em `HistoricoTest.kt`.

## Aba Viagens

- **Resumo do mês:** gasto, km rodados e km/L. As setas vão do mês da primeira viagem até o mês atual. A viagem em andamento entra na soma do mês em que começou.
- **Em andamento:** aparece no topo do mês atual enquanto o motor está ligado ou parou há até 30 min, mesmo que a viagem tenha começado no mês anterior.
- **Lista:** viagens agrupadas pelo dia em que começaram, com o total gasto no dia.
- **Última viagem:** passados os 30 min, aparece na lista como encerrada, mesmo que o banco só a grave quando a próxima começar.
- **Avaliação:** compara o km/L da viagem com a média do tanque em que ela começou.

| Diferença para a média do tanque | Texto |
| --- | --- |
| 5% ou mais acima | ▲ Econômica |
| Menos de 5% | Na média |
| 5% ou mais abaixo | ▼ Gastou mais |

Sem avaliação quando nenhum tanque cobre a viagem ou quando o resto do tanque tem menos de 1 L medido.

## Detalhe da viagem

- Km/L, avaliação, distância, combustível, custo e custo por km.
- Gráfico em barras, com até 15 barras em viagens de até 15 h. Cada barra é km totais por litros totais do trecho (RF-06). Trecho sem dados fica vazio (RF-02).
- Viagens gravadas antes da versão 2 do banco não têm km e litros por trecho e continuam com o gráfico em linha.

## Aba Tanques

- **Tanque em uso:** km/L, km, custo, nível, autonomia e último abastecimento, com o atalho "Corrigir".
- **Etanol ou gasolina:** custo para rodar 100 km com cada combustível, do mais barato ao mais caro. Diferença menor que 1% é empate.
- **Tanques anteriores:** combustível, período, km, km/L e custo por km.

Entram na comparação só os tanques que cumprem tudo isto:

- estão encerrados, têm custo e usaram um único combustível;
- foram abertos por um tanque cheio registrado, porque os km antes do primeiro abastecimento não têm preço;
- esse tanque cheio colocou ao menos metade da capacidade, porque quem só completa ainda roda com o combustível anterior.

Sem a capacidade cadastrada, não há comparação.

## Detalhe do tanque

- Os mesmos números da viagem, comparados com a média dos tanques do mesmo combustível que cumprem as duas últimas regras acima.
- Consumo por dia ou, em tanques com mais de 31 dias, por semana.
- Todos os abastecimentos do tanque, com o percentual de etanol gravado no dia (RF-20). Só o último pode ser corrigido ou excluído.

Um abastecimento pertence ao primeiro tanque que terminou depois dele. Assim nenhum some, mesmo que o trip B seja zerado à mão.

## Corrigir ou excluir um abastecimento

O que rodou depois do abastecimento é refeito com os dados certos: trips A, B e geral, nível do tanque, viagens já gravadas e leituras do gráfico. O resultado é o mesmo de ter registrado certo desde o início.

- **Preço:** muda só o custo.
- **Combustível ou litros:** mudam a mistura e, com ela, os litros calculados a partir do ar. Vazão direta e etanol lido do carro não mudam.
- **Viagem que já estava em andamento no posto:** só muda a parte rodada depois dele.
- **Excluir:** volta ao preço e à mistura de antes.
- **O que o motorista fez depois continua valendo:** trip zerado segue zerado, e a mistura ajustada em Ajustes não volta para a estimativa. Se esse ajuste foi no meio do caminho e o combustível é corrigido depois, o total fica exato e a divisão entre as viagens é proporcional.

Abastecimentos registrados antes desta versão não têm os contadores de ar. Neles, a correção refaz o custo, mas não os litros.

A proposta de calibração (RF-16) compara a bomba com os litros **antes** da calibração, para não calibrar duas vezes.
