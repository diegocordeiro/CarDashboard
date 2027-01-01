# Tarefas do backup

Local no repositório: `specs/backup/tasks.md`

- [x] **B01** Formato do arquivo em `nucleo/backup`, sem Android. Testes: ida e volta; arquivo cortado em qualquer ponto; nome que tenta sair da pasta; versão mais nova; zip de outro app.
- [x] **B02** Cópia íntegra do banco com o app em uso. Verificação: viagens e serviços iguais depois de restaurar.
- [x] **B03** Tela de backup: escolher o lugar, frequência, notas, fazer agora e situação.
- [x] **B04** Backup automático ao fim da viagem e na rotina. Testes: na hora, antes da hora e só manual.
- [x] **B05** Restaurar, com cópia de segurança e volta. Verificação: em um app recém-instalado.
- [x] **B06** Aviso de backup parado.
- [x] **B09** Proteção contra defeito no banco. Verificação: com uma página do banco estragada, o app abre com o resto, avisa, não grava por cima do backup e restaura.

## No celular (só o dono do projeto marca)

- [ ] **B07** Escolher o Google Drive, fazer um backup e ver o arquivo no Drive.
- [ ] **B08** Conferir, no dia seguinte, se o backup automático atualizou o arquivo.
