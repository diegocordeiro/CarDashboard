# Tarefas da manutenção

Local no repositório: `specs/manutencao/tasks.md`

As caixas marcadas têm teste automático ou foram conferidas em um celular virtual. As do fim esperam o dono do projeto.

## Núcleo (`nucleo/contratos` e `nucleo/manutencao`)

- [x] **M01** Tipos: `Peca`, `Servico`, `PlanoRevisao` e `LeituraHodometro`.
- [x] **M02** Hodômetro a partir do último valor informado, e estimativa para um dia passado. Testes: zerar os trips não muda o hodômetro; serviço de outro dia só o corrige se marcar mais que o calculado para aquele dia; valor digitado errado não entra na estimativa.
- [x] **M03** Próxima revisão por km e tempo, com ritmo. Testes: vence no que vier primeiro; início da contagem e sua correção; pouco uso não gera data.
- [x] **M04** Desgaste e duração das trocas. Testes: nome com e sem acento; peça sem limite; peça que deixou de ser acompanhada.
- [x] **M05** Etapas e textos dos avisos. Testes: 1.000 km, 30 dias, limites curtos e uma vez por etapa.
- [x] **M06** Relatório por mês, ano e faixa de km. Testes: as três somas batem; períodos sem R$ por km.
- [x] **M07** Leitura do que o motorista digita: "68.960" é 68960 km e "1.234,56" é R$ 1.234,56.

## App

- [x] **M08** Tabelas novas na versão 4 do banco. Testes: um banco das versões 1, 2 e 3 atualizado fica igual a um novo; nenhuma tabela é apagada.
- [x] **M09** Notas fiscais: foto, galeria ou PDF, com limpeza das que não têm uso.
- [x] **M10** Aba Manutenção com as três seções, primeiro uso e detalhe da peça.
- [x] **M11** Formulários de serviço e de peça, com rascunho.
- [x] **M12** Avisos ao fim da viagem e na rotina diária.
- [x] **M13** Teste de sensores também procura a distância (PIDs 31 e A6).

## No carro (só o dono do projeto marca)

- [ ] **M14** Conferir se o hodômetro do app acompanha o do painel por uma semana.
- [ ] **M15** Rodar o teste de sensores e ver se a ix35 informa a distância.
- [ ] **M16** Receber um aviso real no fim de uma viagem.
