# 001: indicadores de atendimento por REST

**Objetivo.** Demonstrar o fluxo HTTP até o domínio de SLA do Helpdesk
sem expor chamados, nomes de responsáveis ou dados de clientes.

## Critérios de aceitação

1. `GET /api/demo/indicadores` retorna JSON com data de referência,
   total, contagens por status, vencidos e contagens por prioridade.
2. A amostra é fixa: três chamados fictícios, um por status. A data padrão
   é 2026-01-06; nela há um vencido. Consultar 2026-01-07 retorna dois
   vencidos. Chamados resolvidos não entram em vencidos.
3. `data` aceita uma data de calendário no formato ISO (AAAA-MM-DD);
   data vazia ou inválida retorna HTTP 400. POST não é aceito.
4. Nenhuma resposta expõe títulos, descrições, pessoas ou registros
   individuais. A aplicação só usa a amostra em memória e escuta em loopback
   por padrão. A biblioteca existente continua disponível no JAR comum;
   o executável Spring fica em um JAR com sufixo `-demo`.

**Fora do escopo:** autenticação, persistência, operação pública, integração
com dados reais ou alterações na política de SLA existente. Os testes HTTP
exercitam a configuração e o controlador reais em Spring MVC.
