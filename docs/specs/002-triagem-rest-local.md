# Consultar uma fila fictícia pela API local

O assistente da demonstração pode visualizar a fila operacional já calculada
pelo domínio, sem acessar conteúdo de chamados ou mudar seu estado.

## Critérios de aceitação

- GET `/api/demo/triagem` responde em JSON com data de referência e fila dos
  chamados fictícios pendentes na ordem de `filaAtendimento`.
- Cada item tem somente ID, status, prioridade, prazo e sinalizador de atraso,
  sem título, descrição, solicitante, responsável, notas ou histórico.
- A data é opcional e segue a mesma validação e padrão dos indicadores.
  Datas inválidas retornam 400; POST não é aceito.
- Continua sendo uma amostra de demonstração em loopback, sem dados reais.
  O contrato de indicadores, painel e artefatos de build não mudam.
