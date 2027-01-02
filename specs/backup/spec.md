# Backup no Google Drive

Local no repositório: `specs/backup/spec.md`

Atende RF-30 e RNF-09. O pedido do dono do projeto é um backup como o do WhatsApp: automático, no Google Drive dele e com restauração em outro celular.

## Como funciona

- O motorista escolhe uma vez onde guardar, no seletor de arquivos do Android, e aponta para o Google Drive. O app recebe acesso só a esse arquivo.
- Daí em diante, o app grava sempre no mesmo arquivo, `CarDashboard-backup.zip`. Quem envia para a nuvem é o app do Google Drive, com a conta e as regras de dados móveis dele.
- O CarDashboard continua sem permissão de internet.
- Se o arquivo escolhido já tiver um backup, o app pergunta se é para restaurar ou gravar por cima. Um app recém-instalado, ainda vazio, apagaria o histórico antigo.
- Outros apps de nuvem do seletor também servem. Se o lugar escolhido for o próprio celular, o app avisa que isso não protege contra perda do aparelho.

## Quando

- Frequência: diário (padrão), semanal, mensal ou só quando o motorista tocar.
- O app confere se está na hora quando a viagem termina e na rotina de avisos, algumas vezes por dia. Nunca enquanto o motorista escolhe um arquivo.
- Se nada mudou desde o último, não grava de novo.
- Se falhar ou for interrompido, refaz na próxima ocasião. Após 7 dias sem conseguir, ou dois períodos se forem maiores, avisa uma vez.
- A tela mostra a data, o tamanho e o último erro.

## O que entra

| Arquivo no zip | Conteúdo |
| --- | --- |
| `resumo.txt` | Data, versão, aparelho, carro e hodômetro. Vem primeiro |
| `ajustes.txt` | Ajustes do app, inclusive o leitor |
| `consumo.db` | Cópia íntegra do banco: carros, viagens, abastecimentos e manutenção |
| `notas/` | Notas fiscais, se o motorista deixar ligado |
| `fim.txt` | Quantidade de arquivos. Vem por último e prova que o zip está completo |

Ficam de fora o registro de diagnóstico, o serviço que ainda está sendo preenchido e as respostas da [busca da mistura](../mistura/spec.md).

## Restaurar

1. O motorista escolhe o arquivo no Drive. Em um app sem dados, a tela Agora já oferece isso.
2. O app confere se o arquivo está completo, se é do CarDashboard e se o banco abre sem erro.
3. Mostra a data, o carro e o hodômetro do backup e pede confirmação. Se houver respostas da busca da mistura, avisa que elas serão apagadas.
4. Guarda uma cópia dos dados atuais no celular.
5. Troca os dados e volta a funcionar com eles.
6. O arquivo restaurado passa a ser o destino dos próximos backups.

- Um arquivo inválido, incompleto ou de uma versão mais nova do app nunca toca nos dados do celular.
- Um backup de versão antiga é atualizado ao abrir, como em uma atualização do app.
- **Voltar aos dados de antes** desfaz a última restauração. O automático fica desligado, para esses dados não irem por cima do arquivo restaurado.
- Com o motor ligado, o app não restaura: a viagem em andamento ficaria pela metade.
- Se o app fechar no meio da troca, ela termina na próxima abertura. Se a troca falhar, nada muda.

## Para nunca perder o backup bom

- Com o app vazio, o automático não grava. O botão pergunta antes.
- O Android apaga um banco de dados com defeito. O CarDashboard não: guarda o arquivo com defeito no celular, abre com tudo que ainda dá para ler e oferece restaurar na tela Agora. Um carro que se perdeu volta como "Carro 1", com as viagens e os serviços dele.
- Depois de um defeito, o automático e a limpeza de notas param, com uma notificação, até o motorista restaurar ou decidir continuar com os dados de agora.

## Limites

- O arquivo não tem senha: quem entra no seu Google Drive consegue abrir.
- Dois celulares gravando no mesmo arquivo apagam o backup um do outro.
- Com o app do Drive removido ou a conta trocada, o motorista precisa escolher o arquivo de novo.
