# Tarefas da busca da mistura

Local no repositório: `specs/mistura/tasks.md`

- [x] **M01** Lista fechada de perguntas e bloqueio do resto. Teste: BM-02.
- [x] **M02** Regras de quando perguntar e quando desistir, sem Android. Testes: BM-01, BM-03, BM-04 e BM-05 com leitor que recusa, trava, demora a voltar, perde respostas ou fica preso no endereço do motor, e com a ignição desligada ou o app fechado no meio.
- [x] **M03** Prazo curto por pergunta no Bluetooth, com interrupção do leitor.
- [x] **M04** Arquivo de respostas por carro, chave em Ajustes e cartão em Sensores. Teste: uma gravação cortada não estraga o arquivo.
- [x] **M05** Legenda do etanol na aba Tanque da central ([spec](../carro/spec.md)).

## No carro (só o dono do projeto marca)

- [ ] **M06** Ver em Sensores quantas perguntas o motor respondeu depois da primeira viagem.
- [ ] **M07** Conferir se a legenda "~34% de etanol" cabe embaixo do bloco da média.
- [ ] **M08** Enviar as respostas depois de 2 ou 3 abastecimentos com misturas bem diferentes, rodando ao menos 15 min após cada um.
- [ ] **M09** Testar os sensores com a chave ligada e depois desligada, e comparar as leituras por segundo. Em 1/1/2027 eram 3,6. Se caírem com a chave ligada, as perguntas deixam o leitor mais lento.
