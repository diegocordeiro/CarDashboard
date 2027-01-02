# CarDashboard

Consumo do carro ao vivo no Android Auto, ao lado do mapa, com um leitor OBD2 Bluetooth comum.

![Primeiro uso em seis passos: encaixar o leitor OBD2, parear pelo Bluetooth, configurar no app, liberar no Android Auto, abrir na central e ver o consumo ao dirigir](docs/primeiro-uso.gif)

Muitos carros não mostram consumo no painel. O CarDashboard lê os sensores por um ELM327, calcula o consumo e mostra o resultado na central.

**Situação:** estável e em uso em uma Hyundai ix35 2020 flex, com um Galaxy Z Fold7 (Android 17). Outros carros e celulares ainda não foram testados.

## O que mostra

- Consumo instantâneo e média em km/L, litros gastos, km rodados e autonomia.
- Três contadores: **Viagem**, **Tanque** e **Total**.
- Quanto etanol há no tanque, estimado pelos abastecimentos.
- Temperatura externa, com mínima e máxima da viagem, se o carro informar.
- Na tela inicial do Android Auto, um cartão ao lado do mapa. Com o app aberto, quatro abas com os números grandes.
- No celular, custo em reais, histórico com gráficos, abastecimentos e um widget.
- Manutenção: próxima revisão, desgaste das peças, avisos e custos por mês, ano e km.

O cálculo considera a mistura de etanol e gasolina, com o percentual de etanol da gasolina ajustável. Dá para cadastrar mais de um carro.

O app só lê dados: não apaga falhas nem altera nada no carro. Com o carro parado, ele também tenta ler a mistura de etanol direto do motor; para desligar, use **Ajustes > Buscar a mistura no carro**. Também não usa internet nem localização. Tudo fica no celular, a não ser que você ligue o [backup](#backup-no-google-drive).

## O que você precisa

- Celular com Android 14 ou mais recente.
- Leitor ELM327 com **Bluetooth clássico**. Modelos só BLE ou Wi-Fi não funcionam.
- Central com Android Auto. Sem ela, o app funciona só no celular.

## Baixar o APK pronto

1. Entre na sua conta do GitHub, que é exigida para baixar.
2. Abra [Actions](https://github.com/diegocordeiro/CarDashboard/actions/workflows/build.yml?query=branch%3Amain) e toque no build mais recente com o sinal verde.
3. Em **Artifacts**, no fim da página, baixe **CarDashboard-apk**.
4. Extraia o zip no celular, toque no APK e permita a instalação de fontes desconhecidas.

O GitHub apaga os arquivos antigos depois de algum tempo. Se o APK não aparecer, abra um build mais novo.

**Para atualizar, instale por cima.** Desinstalar apaga o histórico. Se precisar, faça um backup antes.

## Primeiro uso no carro

Faça com o carro parado e em lugar ventilado, porque o motor precisa ficar ligado em alguns passos.

1. **Encaixe o leitor.** A tomada OBD2 costuma ficar embaixo do painel, do lado do motorista. Ligue a ignição.
2. **Pareie pelo Bluetooth.** Nas configurações do celular, procure "OBDII" ou parecido. O código costuma ser 1234 ou 0000.
3. **Configure o app.** Abra o CarDashboard e aceite as permissões. Em **Ajustes**:
   - escolha o **Leitor OBD2**;
   - em **Editar carro**, informe o nome, o tanque, o motor e o **Bluetooth da central**, que faz o app conectar sozinho.
4. **Libere no Android Auto.** Esse passo só é feito uma vez:
   - no celular, abra Configurações > Aplicativos > Android Auto > Configurações adicionais no app;
   - toque 10 vezes em **Versão** para ativar o modo desenvolvedor;
   - no menu de três pontos, abra **Configurações do desenvolvedor** e marque **Fontes desconhecidas**.
5. **Abra na central.** Conecte o celular ao carro, ligue o motor e toque no CarDashboard. Se aparecer uma tela com botão de pausar, toque na seta de voltar para ver as abas.
6. **Dirija.** O app grava a viagem sozinho. O cartão aparece ao lado do mapa. Os botões ao lado do pausar trocam de contador e mostram a temperatura externa.

Depois, faça dois ajustes que melhoram o resultado:

- **Registre um tanque cheio** no app. A autonomia e o custo dependem disso. No tanque cheio seguinte, o app compara o cálculo com a bomba e propõe uma correção.
- Nas configurações do Android, deixe a bateria do app como **Sem restrições**, para a gravação não ser interrompida.

### Se algo não funcionar

| Problema | O que fazer |
| --- | --- |
| Não conecta ao leitor | Feche o Car Scanner ou outro app de OBD2. O leitor atende um app por vez |
| O app não aparece na central | Confira **Fontes desconhecidas**, veja se ele está marcado em **Personalizar tela de início** e reconecte o celular |
| A música perdeu o cartão | Desligue **Ajustes > Mostrar no carro** ou teste outro **Modo** |
| O consumo parece errado | Registre dois tanques cheios e aceite a correção proposta |
| Quero ver quais sensores o carro informa | Use **Ajustes > Sensores do carro** |

Para conhecer o app sem carro, ligue **Ajustes > Simular um carro**. Os dados falsos ficam separados dos reais.

## Manutenção do carro

Na aba **Manutenção**, informe o hodômetro, de quanto em quanto fazer a revisão e, se lembrar, a última. Daí em diante, o app soma os km de cada viagem.

- **Revisão:** quanto falta, por km e por tempo, e os km rodados de cada peça acompanhada.
- **Serviços:** peças, preços, nota fiscal em foto ou PDF e mão de obra. Para repetir uma revisão, toque em **Copiar da última revisão**.
- **Custos:** combustível e manutenção juntos, com o R$ por km.

Para ser avisado da troca de óleo, por exemplo, ligue **Acompanhar o desgaste** ao lançar a peça e informe o limite. O aviso chega ao celular 1.000 km ou 30 dias antes, ao fim de uma viagem.

Viagens feitas sem o leitor não entram na conta. De vez em quando, compare com o painel do carro e corrija tocando no hodômetro.

## Backup no Google Drive

Funciona como o do WhatsApp, usando o app do Google Drive que já está no celular.

- **Para ligar:** em **Ajustes > Backup**, toque em **Escolher o Google Drive**, abra o Drive no menu da tela seguinte e toque em **Salvar**. O arquivo passa a ser atualizado sozinho, todo dia.
- **Para restaurar em outro celular:** instale o app e o Google Drive, abra a mesma tela e toque em **Restaurar um backup**.

O arquivo leva o histórico, a manutenção, as notas e os ajustes. Ele não tem senha: quem entra na sua conta do Google consegue abrir. Use cada arquivo em um celular só, porque o último a gravar substitui o anterior.

## Compilar sua própria versão

### No computador

Você precisa do JDK 17 e do Android SDK 36. O Android Studio instala os dois.

```bash
git clone https://github.com/diegocordeiro/CarDashboard.git
cd CarDashboard
./gradlew test            # testes dos cálculos
./gradlew installDebug    # instala no celular ligado por USB
```

No Windows, use `gradlew.bat`. A versão instalada assim usa o identificador `com.cardashboard.app.dev` e convive com o APK pronto.

### No GitHub, com a sua assinatura

O Android só aceita uma atualização assinada com a mesma chave. Por isso, um fork precisa de uma chave própria:

1. Faça um fork e ative a aba **Actions** nele.
2. Crie a chave, com uma senha sem espaços nem dois-pontos:

   ```bash
   keytool -genkeypair -keystore minha-chave.p12 -storetype PKCS12 -alias cardashboard \
     -keyalg EC -groupname secp256r1 -validity 18250 -dname "CN=CarDashboard"
   ```

3. Gere o texto do segredo, trocando `SENHA` pela sua:

   ```bash
   printf '%s:%s' 'SENHA' "$(base64 < minha-chave.p12 | tr -d '\n')"
   ```

4. No fork, abra Settings > Secrets and variables > Actions, crie o segredo `ASSINATURA` e cole o resultado.
5. Registre a impressão digital da chave e envie a mudança. No macOS, troque `sha256sum` por `shasum -a 256`:

   ```bash
   keytool -exportcert -keystore minha-chave.p12 -alias cardashboard | sha256sum | cut -d' ' -f1 > app/assinatura.sha256
   git commit -am "Usa minha chave de assinatura" && git push
   ```

6. O APK assinado aparece em **Actions**. Sem o segredo, o build só roda os testes.

**Nunca envie a chave ou a senha ao repositório.** Guarde uma cópia fora do GitHub: sem ela, não há como atualizar o app sem perder os dados. Para instalar sua versão no lugar do APK pronto, desinstale o anterior.

## Limites conhecidos

- O consumo é calculado, não medido. Quando o carro não informa o fluxo de ar, como na ix35, o app estima pela pressão do coletor. A precisão ainda não foi medida contra a bomba.
- O Android Auto trata o CarDashboard como app de mídia. Por isso o cartão tem um botão de pausar e pode ocupar o lugar da música.
- A autonomia é uma estimativa. Não conte com os últimos quilômetros.
- O hodômetro da manutenção é a soma do que o leitor mede. Se o carro andar sem o leitor, é preciso corrigir.

## Para desenvolvedores

Kotlin com a API nativa do Android, sem bibliotecas externas. Os cálculos ficam em `nucleo`, que não depende do Android, e o resto em `app`.

O projeto é guiado por especificações: comece por [CLAUDE.md](CLAUDE.md) e [specs/requisitos.md](specs/requisitos.md). O andamento está em [specs/status.md](specs/status.md).

A fonte Barlow usa a licença OFL, incluída em `app/src/main/assets/Barlow-OFL.txt`.
