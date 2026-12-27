# Resultado da etapa 0

## Sensores, 27/12/2026, ix35, leitor ELM327 v2.1

- Conexão por Bluetooth clássico funcionou.
- Fórmula escolhida: **MAP**. A ix35 não informa MAF (0110) nem vazão (015E).
- Etanol: **ausente** (0151, 0152 e 220052). A mistura vem dos abastecimentos.
- Nível do tanque (012F): ausente. A autonomia depende de um tanque cheio registrado.
- Utilizáveis: 0103, 0104, 0106, 0107, 010B, 010C, 010D, 010F, 0111 e 0144, com 100% de respostas.
- Cada consulta leva cerca de 0,125 s. O ciclo do app, com 5 consultas, leva cerca de 0,6 s.

Marcha lenta: cerca de 900 rpm, 31 kPa e 40 °C. A fórmula MAP dá 1,6 L/h com gasolina E32, valor que pode estar alto: a eficiência volumétrica fixa de 0,85 tende a superestimar com pouca carga. Conferir com a bomba (RF-16) antes de mudar a fórmula.

## Cartão

- PA-01 falhou na primeira tentativa: o app não apareceu na lista. Falta confirmar se Fontes desconhecidas está ativa.
- O cartão da central é horizontal, com texto e botões sobre a capa. Por isso o estilo padrão passou a ser "Texto e gráfico" (RF-10).
- PA-02 a PA-06: a testar.
