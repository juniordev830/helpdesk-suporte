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

## Filtro por vencimento

`GET /api/demo/triagem?vencido=true|false` aceita apenas `true` (pendentes
vencidos) ou `false` (pendentes não vencidos), inclusive quando combinado
com `data`. Um chamado com prazo na data de referência ainda não venceu.
A ausência da opção preserva a lista completa e sua ordem. Se não houver
resultado, responde 200 com lista vazia; valor vazio ou diferente dos dois
literais responde 400. Sem campos adicionais nem mutação.

## Filtro por status pendente

`GET /api/demo/triagem?status=ABERTO|EM_ATENDIMENTO` filtra pelo estado
atual exato. Ausência preserva a fila e a ordem vigentes. O filtro
combina com `data` e `vencido`; nenhuma correspondência retorna 200
com lista vazia. Estado resolvido, vazio ou não reconhecido retorna
400, pois a fila só oferece estados pendentes. Não muda campos,
indicadores nem o estado dos chamados.
## Filtro por data de prazo

`GET /api/demo/triagem?prazo=AAAA-MM-DD` retorna apenas chamados pendentes
cuja data de prazo seja igual à solicitada. O parâmetro não muda a data de
referência de SLA (`data`), a ordem ou os campos de resposta. Pode ser
combinado com `data`, `vencido` e `status`. Sem correspondência, retorna
200 com lista vazia; data vazia, inválida ou fora do formato retorna 400.

## Intervalo de datas de prazo

`GET /api/demo/triagem?prazoDe=AAAA-MM-DD&prazoAte=AAAA-MM-DD` seleciona
prazos entre as duas datas, inclusive. Ambos os limites são opcionais,
e cada um pode ser usado sozinho. A ordem e o formato da fila são
preservados. O intervalo pode ser combinado com `data`, `vencido` e `status`;
o atraso continua sendo calculado pela data de referência. Sem
correspondências, a resposta é 200 com lista vazia. Datas inválidas,
intervalo invertido ou uso de `prazo` junto a qualquer limite retornam 400.
## Paginação da triagem

`limite` aceita inteiros de 1 a 200 e seleciona a primeira página por
padrão. `pagina` começa em 1 e exige `limite`; parâmetros fora do intervalo
retornam 400. Os filtros e a ordem são aplicados antes da paginação.
Uma página além do resultado retorna 200 com lista vazia. O formato de
resposta é o mesmo, e sem os parâmetros a fila continua completa.
