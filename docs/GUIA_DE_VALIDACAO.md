# Roteiro de manutenção — Helpdesk Suporte

## O que o código faz

Biblioteca Java 17 de chamados, eventos, SLA e relatórios CSV/Markdown, com persistência em memória.

## Arquivos de referência

`CentralAtendimento.java`, `PoliticaSla.java`, `CsvChamados.java`, `RelatorioHelpdesk.java` e testes de domínio.

## Executar verificações

`mvn -B test`.

Use ambiente local e dados fictícios. O CI complementa, mas não substitui a inspeção do comportamento e das entradas de fronteira.

## Testes que não podem regredir

Verificar cálculo de prazo em fins de semana/feriados, relatórios com caracteres hostis, exportação CSV segura, paginação e eventos em ordem cronológica. Para o CSV, teste 100 mil unidades UTF-16 por campo decodificado e uma unidade além do limite, com e sem aspas e com aspas duplicadas.

Valide o [candidato interno](CANDIDATO.md) com `python3 scripts/test_candidate.py`: pacote byte a byte reproduzível, manifesto, lista explícita, recusa de sobrescritas e aliases, identidade e metadados da fonte, mudanças durante a coleta, limite de 2 MiB por fonte, permissões privadas POSIX, limpeza após falha e execução do consumidor Java da extração. O Maven e os testes do painel/contêiner no CI completam o teste do pacote, sem publicar arquivos.

## Próxima melhoria útil

Persistência e restauração de chamados ainda faltam. Não registrar dados pessoais em fixtures de exemplo ou documentos versionados.

### Antes de abrir PR

- [ ] Teste ou exemplo reproduzível para a alteração.
- [ ] README atualizado se o comando ou escopo mudou.
- [ ] Dados privados e segredos fora do controle de versão.
- [ ] Revisão em branch, sem merge automático.

## Integridade do relógio de auditoria

A regressão injeta um relógio fictício que falha antes da preparação do evento. Compare os snapshots completos antes/depois de atribuição, resolução, alteração de categoria, nota e etiquetas recusadas. A abertura consulta um único instante para a data local e auditoria. Operações idempotentes não consultam o relógio. Essa garantia trata falhas de preparação em memória, não persistência ou falhas fatais da JVM.

## Pesquisa e CSV por página

Teste filtros inválidos com catálogo vazio e status sem correspondência. A exportação integral e paginada recusa documentos acima de 2 milhões de unidades UTF-16, campos decodificados acima de 100 mil após neutralização de fórmulas e mais de 10 mil linhas incluindo cabeçalho; teste limites e preserve o catálogo. A exportação paginada deve coincidir com a pesquisa, manter proteção de fórmula mesmo após BOM e espaços Unicode (incluindo espaço não separável), devolver somente cabeçalho quando vazia e preservar chamados/auditoria.

## Relatórios Markdown

Teste campos sintéticos contendo imagem/link Markdown, formatação e entidades HTML; devem permanecer texto escapado, sem alterar o chamado. Controles de terminal e direcionais explícitos devem aparecer como U+XXXX; o relatório não deve emitir esses caracteres literalmente. Texto RTL normal e emoji com ZWJ continuam legíveis. Compare o resumo agregado com as métricas originais, incluindo janela de dois dias corridos e catálogo vazio. O resumo não deve listar valores de campos livres nem registros individuais. Mantenha a visão detalhada para uso local e revise ambas antes de compartilhar.

### Validação após normalização

Os testes de domínio cobrem valores que se tornam vazios após a normalização (`trim`), inclusive na abertura, autor do primeiro evento, atribuição, nota, categoria e busca. As operações inválidas preservam o estado, a sequência de identificadores e o histórico; consultas e exportações com busca inválida são recusadas. Textos legítimos e a representação segura de controles em relatórios continuam suportados.

- Com relógio fictício, registrar um evento e retroceder um segundo: atribuição, resolução, etiquetas, categoria e nota devem falhar antes de alterar o chamado ou auditoria; operações sem efeito continuam idempotentes, instantes iguais são aceitos e a operação volta a funcionar com instante posterior.

No planejamento de prazos, abra chamados fictícios com prioridades distintas, resolva um e compare as faixas de vencidos, hoje, próximos e posteriores. Verifique a janela zero, rejeição acima de 365, imutabilidade do mapa e ausência de campos individuais no Markdown. O exemplo Java do pacote extraído exercita a nova consulta.

A consulta `resumoSituacaoEm(Instant)` deve ignorar aberturas posteriores à
referência, respeitar limites inclusivos e a ordem de registro quando os instantes
coincidem, e manter contagens estáveis após notas. O exemplo de consumidor
também verifica a situação resolvida no instante da resolução.
