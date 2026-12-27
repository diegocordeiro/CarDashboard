# CarDashboard

App Android que lê um ELM327 Bluetooth, calcula o consumo do carro e mostra o resultado ao lado do mapa no Android Auto.

**Situação: primeira versão, ainda não testada em um carro.** Os cálculos têm testes automáticos. Bluetooth, Android Auto e telas dependem do roteiro abaixo.

## O que faz

- Consumo instantâneo, média, litros, km e custo por trip: A (viagem), B (tanque) e geral.
- Cartão no Android Auto com barra de consumo, além de um widget comum.
- Mistura de etanol lida do carro, quando ele informa, ou estimada pelos abastecimentos.
- Percentual de etanol na gasolina ajustável, sem alterar o histórico.
- Mais de um carro, cada um com seu tanque, histórico e calibração.
- Só leitura: o app não apaga falhas nem altera nada no carro. Não usa internet nem localização.

## Instalar

1. Abra a aba **Actions** deste repositório, entre no build mais recente e baixe `CarDashboard-apk`.
2. Extraia o arquivo e instale o APK no celular.
3. Pareie o ELM327 no Bluetooth do celular. O código costuma ser 1234 ou 0000.
4. No app, em **Ajustes**, escolha o leitor e informe a capacidade do tanque.
5. Em **Ajustes > Editar carro**, escolha o Bluetooth da central, para o app conectar sozinho.
6. No Android, deixe a bateria do app como **Sem restrições**.

Para atualizar, instale o APK novo por cima do antigo. **Não desinstale**: isso apaga o histórico, que fica só no celular.

## Assinatura

O Android só atualiza um app se o APK novo tiver a mesma assinatura. A chave fica no segredo `ASSINATURA` do GitHub (Settings > Secrets and variables > Actions), no formato `senha:keystore em base64`.

- Sem o segredo, a compilação roda os testes, mas não publica APK.
- A compilação falha se a assinatura for diferente da registrada em `app/assinatura.sha256`.
- Guarde uma cópia do segredo fora do GitHub, que não permite lê-lo de volta. Sem ela, não há como atualizar o app sem perder os dados.

## Ver no Android Auto

1. Nas configurações do Android Auto, toque várias vezes na versão para ativar o modo desenvolvedor.
2. Nas configurações do desenvolvedor, ative **Fontes desconhecidas**.
3. Conecte o celular ao carro e abra o CarDashboard na lista de apps.

O app se apresenta como app de mídia para ocupar o cartão ao lado do mapa. Por isso, ele pode substituir os controles da música. Os modos M1, M2 e M3, em Ajustes, servem para descobrir qual convive melhor com ela.

## Testar sem carro

Em Ajustes, ligue **Simular um carro**. Os dados falsos ficam em um carro separado.

## Desenvolvimento

O projeto segue SDD: comece por [CLAUDE.md](CLAUDE.md), [specs/requisitos.md](specs/requisitos.md) e [specs/prova/spec.md](specs/prova/spec.md). O andamento está em [specs/status.md](specs/status.md).

A fonte Barlow é distribuída sob a licença OFL, incluída em `app/src/main/assets/Barlow-OFL.txt`.
