# 002: painel Angular de indicadores de atendimento

## Objetivo e escopo

Mostrar, em português, os indicadores da amostra fictícia do Helpdesk via
`GET /api/demo/indicadores` (spec 001), sem alterar a biblioteca Java, a API,
a política de SLA ou alimentar o painel com dados reais.

## Critérios de aceitação

1. No primeiro acesso, exibir a referência 06/01/2026 e os contadores
   total 3, abertos 1, em atendimento 1, resolvidos 1 e vencidos 1.
2. Ao consultar 07/01/2026, exibir a nova referência e 2 vencidos sem
   recarregar a página. Não enviar consultas com o campo de data vazio.
3. Quando a API falhar, mostrar uma mensagem em português, sem manter
   resultados da consulta anterior como se fossem atuais. Permitir tentar
   novamente. O painel usa estados de carregamento e erro acessíveis.
4. Usar a mesma origem no navegador e um proxy local para o Spring no modo
   de desenvolvimento, ambos em loopback. Nenhuma mutação, implantação
   pública, conta externa ou mudança de CORS.

## Estrutura, execução e teste

- `painel/src/`: aplicação Angular standalone, TypeScript estrito,
  sinais para estado e HttpClient para consultar a API.
- Na raiz: `mvn -B package` e `java -jar target/*-demo.jar`.
- Em `painel/`: `npm ci`, `npm run build` e `npm start`.
- `painel/e2e/`: Playwright exercita a primeira tela, nova consulta,
  validação no formulário e falha/recuperação com o Spring local. O
  GitHub Actions testa o painel sem substituir a verificação Java atual.
