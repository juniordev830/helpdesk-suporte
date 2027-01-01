# Helpdesk Suporte

**Navegação** · [Funcionalidades](#funcionalidades) · [Requisitos e execução](#requisitos-e-execução) · [Exemplo de uso](#exemplo-de-uso) · [Código e estudo](docs/ENGENHARIA_REVERSA.md)

Núcleo de gestão de chamados de TI em **Java 17**, com prioridades, prazos, responsáveis, auditoria, indicadores e relatórios. A expansão mantém a API original `HelpdeskService` e `Chamado` e adiciona uma camada operacional independente.

A consulta Java `filaAtendimento(hoje)` lista chamados pendentes, começando pelos vencidos e ordenando então por prioridade, prazo e ID. Não altera os chamados nem a ordem da pesquisa geral.

## Arquitetura e fluxo dos dados

<!-- mapa-arquitetura: referencia-2026-12-17 -->
```mermaid
flowchart TD
    subgraph MAPA["Fluxo do projeto"]
        subgraph inputs["Interfaces"]
            java("Chamadas da aplicação<br/>Java")
            painel("Painel Angular<br/>painel/src/main.ts")
        end
        subgraph demo["Demonstração local"]
            rest("Endpoints GET com dados fictícios<br/>IndicadoresDemoController.java")
        end
        subgraph domain["Biblioteca"]
            legacy("API original<br/>HelpdeskService.java")
            central("Chamados e auditoria pré-validada · ordem temporal<br/>CentralAtendimento.java")
            sla("Prazos em dias úteis<br/>PoliticaSla.java")
        end
        subgraph outputs["Exportações Java"]
            csv("CSV protegido e limites de leitura e exportação<br/>CsvChamados.java")
            markdown("Relatório Markdown · controles visíveis<br/>RelatorioHelpdesk.java")
        end
        subgraph build["Empacotamento separado do runtime"]
            candidate("ZIP de fontes e SHA-256 · coleta limitada e revalidação<br/>scripts/package_candidate.py")
        end
        painel -->|"consulta indicadores"| rest
        rest -->|"consulta central de demonstração"| central
        java -->|"usa API original"| legacy
        java -->|"opera chamados"| central
        central -->|"calcula prazos"| sla
        central -->|"exporta todos ou página filtrada"| csv
        markdown -->|"lê chamados, métricas, faixas, fluxo e situação histórica"| central
        central -.->|"fontes e testes"| candidate
        painel -.->|"fontes e lockfile"| candidate
        rest -.->|"fontes da API"| candidate
    end

    classDef blue fill:#DCEBFA,stroke:#54779D,color:#172B41
    classDef green fill:#DDF0E5,stroke:#51846D,color:#183A2B
    classDef peach fill:#FBE8D7,stroke:#A37549,color:#462E1B
    classDef rose fill:#F7DFE8,stroke:#9B6280,color:#43243A
    class java,painel blue
    class rest green
    class legacy,central,sla peach
    class csv,markdown,candidate rose
    style inputs fill:#F1F6FD,stroke:#54779D,color:#172B41,rx:12,ry:12
    style demo fill:#EFF8F2,stroke:#51846D,color:#183A2B,rx:12,ry:12
    style domain fill:#FFF6ED,stroke:#A37549,color:#462E1B,rx:12,ry:12
    style outputs fill:#FDF1F5,stroke:#9B6280,color:#43243A,rx:12,ry:12
    style build fill:#FDF1F5,stroke:#9B6280,color:#43243A,rx:12,ry:12
    style MAPA fill:#e4e8fb,stroke:#9b8cba,color:#232642,rx:14,ry:14
    linkStyle default stroke:#51466e,stroke-width:2px
```

A [camada operacional](src/main/java/br/junior/helpdesk/CentralAtendimento.java)
é independente da API Java original. O [controlador de demonstração](src/main/java/br/junior/helpdesk/api/IndicadoresDemoController.java)
monta a central com dados fictícios para as consultas do [painel](painel/).
A rota de triagem é consultada diretamente por HTTP, não pelo painel. As exportações da biblioteca não são rotas HTTP; o painel não abre nem atualiza chamados.

## Funcionalidades

- Abertura, atribuição e resolução de chamados com validação de entradas. Campos obrigatórios e a busca são validados também após a normalização; um texto que se torna vazio não cria um chamado sem auditoria, não consome identificador, não altera um responsável e não gera uma consulta sem filtro.
- Prazos de SLA em dias úteis por prioridade, considerando fins de semana e feriados configuráveis.
- Histórico imutável de eventos: abertura, atribuição, resolução, notas, etiquetas e categorias. Ao vincular um `HelpdeskService` vazio à central, a escrita passa a ser exclusiva da central, evitando alterações sem auditoria. A referência original continua disponível para consultas somente leitura; não pode ser vinculada a uma segunda central. A central prepara o evento (e consulta o relógio) antes das mudanças; se a preparação falhar, o chamado e o histórico permanecem iguais. A abertura usa o mesmo instante para a data inicial e o primeiro evento. Se o relógio retroceder para antes do último evento daquele chamado, a central recusa a alteração antes de modificar o estado ou histórico; instantes iguais são aceitos. A operação pode ser repetida quando o relógio voltar ao intervalo válido; não são inventados instantes de auditoria. Operações idempotentes não exigem outro evento.
- Busca por título e descrição; filtros por status, prioridade, responsável, categoria, etiqueta e vencimento.
- Paginação limitada a 200 itens e ordenação por prioridade, prazo e identificador.
- Indicadores de chamados abertos, em atendimento, resolvidos, vencidos, categorias e responsáveis.
- Exportação CSV com neutralização de fórmulas de planilhas e parser CSV com limites de segurança: 2 milhões de unidades UTF-16 no documento, 10 mil linhas, 100 colunas e 100 mil unidades UTF-16 por campo decodificado, com ou sem aspas. Os mesmos limites se aplicam à exportação, incluindo cabeçalho, aspas, CRLF e prefixo de proteção de fórmulas; use filtros/paginação para reduzir relatórios grandes. A proteção acrescenta um apóstrofo antes do campo quando o primeiro caractere significativo é =, +, - ou @, inclusive após BOM e espaços Unicode; não modifica o chamado original nem garante a interpretação de todos os leitores de planilha.
- Relatório Markdown de atendimento com escape de texto não confiável e representação visível de controles de terminal, direcionalidade explícita e separadores Unicode, sem modificar o cadastro original.
- Testes automatizados de fluxos normais, entradas inválidas, limites, imutabilidade e relatórios.

## Requisitos e execução

Instale o JDK 17 ou superior e o Maven 3.9 ou superior.

```bash
mvn -B test
```

O workflow `.github/workflows/ci.yml` executa os testes e empacota os dois JARs nos pushes e nas Pull Requests. Antes de executar a demonstração, o CI também verifica as versões das bibliotecas realmente presentes no JAR executável; essa verificação se aplica ao painel e ao contêiner. Para repeti-la localmente:

```bash
mvn -B package
python3 scripts/verificar_runtime.py target/helpdesk-suporte-1.0.0-SNAPSHOT-demo.jar
```

O Tomcat embarcado usa a versão **11.0.30** (core, EL e WebSocket alinhados)
e o SnakeYAML usa **2.7**, por atualização preventiva das dependências
gerenciadas do Spring Boot. Consulte os [avisos de segurança do Tomcat](https://tomcat.apache.org/security-11.html#Fixed_in_Apache_Tomcat_11.0.30)
e o [histórico de alterações do SnakeYAML](https://github.com/snakeyaml/snakeyaml/blob/master/src/changes/changes.xml).
A atualização não altera as interfaces da biblioteca ou a finalidade
da API fictícia; a verificação das versões não substitui uma auditoria de
todas as dependências nem autoriza exposição pública.

## Pacote de fontes para validação interna

Python 3 e JDK 17+: gere e valide um ZIP reproduzível com manifesto
SHA-256, lista explícita de fontes, documentação, testes, configurações e
lockfile do painel. Não inclui binários, dados reais, arquivos locais ou
segredos; não substitui arquivos existentes.

```bash
python3 scripts/package_candidate.py /tmp/helpdesk-source.zip
python3 scripts/test_candidate.py
```

O CI constrói a biblioteca e a API, testa o consumidor Java, o painel e o
contêiner a partir do pacote extraído. O ZIP de fontes rejeita aliases e fontes
acima de 2 MiB (limite também aplicado à leitura), revalida a identidade e os
metadados de cada fonte durante a coleta e novamente antes de iniciar o ZIP.
Alterações detectadas abortam a coleta; não se trata de snapshot atômico.
O ZIP é criado com acesso restrito em POSIX e remove arquivos incompletos após falha. Veja o [guia do candidato](docs/CANDIDATO.md)
para extração, validação, limites e reversão. O pacote não autoriza distribuição
comercial: os direitos e licenças de redistribuição ainda estão pendentes.

## API REST local de demonstração

```bash
mvn -B package
java -jar target/helpdesk-suporte-1.0.0-SNAPSHOT-demo.jar
```

Em outro terminal:

```bash
curl 'http://127.0.0.1:8080/api/demo/indicadores?data=2026-01-07'
```

A rota de indicadores usa a política de SLA do domínio e retorna só contagens
de três chamados fictícios. O parâmetro `data` é opcional e o calendário
de demonstração é fixo. Não use dados reais nem exponha a API na internet.
O JAR sem o sufixo `-demo` continua sendo a biblioteca Java.
Confira o [contrato e os critérios de aceitação](docs/specs/001-indicadores-rest.md).

A fila fictícia também pode ser consultada com
`curl 'http://127.0.0.1:8080/api/demo/triagem?data=2026-01-07'`.
A rota lista somente os chamados pendentes, na ordem de triagem, sem títulos,
nomes, notas ou histórico. Use `vencido=true` para consultar só os vencidos
ou `vencido=false` para os não vencidos; chamados com prazo na data de
referência ainda não estão vencidos. Combine com `status=ABERTO` ou
`status=EM_ATENDIMENTO` para consultar apenas um dos estados da fila.
Para ver somente os chamados com vencimento num dia específico, use
`prazo=AAAA-MM-DD`; por exemplo, `/api/demo/triagem?prazo=2026-01-06`.
Para focar a fila, use `prioridade=BAIXA|MEDIA|ALTA|CRITICA` na triagem.
O filtro é opcional, combina com os demais e não altera a ordem da fila.
Uma prioridade inválida retorna HTTP 400.

O prazo filtrado não altera a data de referência usada para decidir se um
chamado está vencido. É possível combinar `prazo` com os demais filtros.
Para filtrar um intervalo inclusivo de vencimentos, use
`/api/demo/triagem?prazoDe=2026-01-05&prazoAte=2026-01-06`. É possível
informar só um limite. A data de referência (`data`) e os filtros `vencido`
e `status` continuam independentes do intervalo. Use `prazo` separadamente
para consultar uma data exata; misturar os filtros de prazo retorna 400.
Para consultar parte da fila, use `limite=1` para a primeira página, ou
`pagina=2&limite=1` para a seguinte. A paginação ocorre depois dos filtros,
preserva a ordem e aceita limites de 1 a 200. Uma página além do resultado
retorna uma lista vazia; sem paginação a resposta continua completa.
Veja o [contrato da triagem](docs/specs/002-triagem-rest-local.md).

## Painel Angular de demonstração

O painel local consome a API acima e mostra os indicadores da amostra
fictícia por data. Não precisa de banco de dados, conta ou dados de clientes.
Se a API devolver uma resposta incompleta ou contagens inválidas, mesmo com
HTTP 200, o painel mostra uma mensagem de erro e permite tentar de novo,
sem exibir indicadores parciais. Também rejeita dados com a referência diferente da consulta, quando os totais por situação ou prioridade não conferem, ou quando a contagem de vencidos supera a de pendentes.

1. Compile o Java com `mvn -B package` e inicie o JAR de demonstração
   conforme a seção anterior.
2. Com Node.js 22.22.3 ou posterior da série 22 e npm, execute:

   ```sh
   cd painel
   npm ci
   npm start
   ```

Abra `http://127.0.0.1:4200`. O servidor Angular encaminha somente a rota de
indicadores para o Spring em `127.0.0.1:8080`, sem precisar abrir CORS.
Para compilar o painel, use `npm run build`. Para rodar os testes de
navegador, feche os servidores de demonstração, execute
`npm exec -- playwright install chromium` e depois `npm run test:e2e` em
`painel/`; os testes iniciam o JAR já compilado e o Angular.

Este fluxo é local. O build do front-end pode ser hospedado como arquivos
estáticos, mas uma implantação precisaria encaminhar a API na mesma origem.
Nenhum ambiente público está configurado neste projeto.

## API em contêiner de demonstração

Com Java 17, Maven e Docker, compile e construa a imagem local:

```sh
mvn -B clean package
docker build --network none -t helpdesk-demo:local .
docker run --rm --read-only --tmpfs /tmp:rw,nosuid,nodev,mode=1777 --cap-drop ALL --security-opt no-new-privileges -p 127.0.0.1:8080:8080 helpdesk-demo:local
```

Consulte `http://127.0.0.1:8080/api/demo/indicadores`. Use a publicação
de porta em loopback mostrada acima; a API é fictícia e não tem autenticação.
O contêiner executa somente a API, sem o painel Angular. A versão sem
contêiner mantém o endereço local padrão.

O GitHub Actions constrói e inicia a imagem num runner descartável,
verifica a API e remove o contêiner de teste. Não envia a imagem a um
registro nem implanta um serviço público. Para repetir essa verificação
com Docker, Bash, curl e Python 3, execute
`bash scripts/testar-container-demo.sh` após compilar o JAR.

## Exemplo de uso

Execute o [exemplo completo](examples/PrimeiroChamado.java) na raiz do
clone. Ele abre, atribui e resolve um chamado fictício, sem iniciar a API,
abrir um banco de dados ou gravar arquivos de chamados.

```bash
mvn -B compile
java --class-path target/classes examples/PrimeiroChamado.java
```

O relógio fixo deixa a saída reproduzível. A prioridade alta vence no
próximo dia útil; depois de resolvido, o chamado sai da fila, mas seus
três eventos continuam na auditoria:

```text
Prazo: 2026-01-06
Pendentes antes de resolver: 1
Alta, próximos dois dias: 1
Pendentes após resolver: 0
Eventos de auditoria: 3
```

## Exportar apenas a página selecionada

A biblioteca mantém `central.exportarCsv()` para exportação completa e
oferece `central.exportarCsv(filtro, pagina, tamanho)` para limitar a saída
ao mesmo recorte da pesquisa. Por exemplo, dentro do consumidor Java:

```java
var filtro = CentralAtendimento.Filtro.todos().comStatus(Chamado.Status.ABERTO);
String csv = central.exportarCsv(filtro, 0, 20);
```

As páginas começam em zero e aceitam de 1 a 200 itens. A ordem é por
prioridade decrescente, prazo e ID; uma página vazia contém somente o
cabeçalho. A exportação recusa um resultado que exceda os limites do parser, sem truncar campos nem modificar chamados. A paginação pode reduzir o tamanho total, mas não reduz um campo individual. A consulta não modifica chamados nem eventos. Os filtros são
validados antes de percorrer os registros, inclusive quando não há
correspondências: omita um filtro de texto com `null`, não com texto
vazio; etiqueta inválida e filtro de vencimento sem data são recusados.
O CSV ainda inclui os campos detalhados dos chamados selecionados,
portanto revise o conteúdo antes de compartilhá-lo. Esta opção pertence
à biblioteca local, não ao endpoint demonstrativo HTTP.

## Política padrão de SLA

| Prioridade | Dias úteis até o vencimento |
|---|---:|
| CRITICA | 0 |
| ALTA | 1 |
| MEDIA | 3 |
| BAIXA | 5 |

O vencimento ocorre no fim da data calculada. Um chamado só é considerado vencido quando a data consultada é posterior ao prazo. Uma abertura em fim de semana é normalizada para o próximo dia útil.

A política é imutável e pode ser personalizada com `comFeriado`, `semFeriado` e `comPrazo`.

## Organização

- `Chamado`: entidade original imutável e regras de ciclo de vida.
- `HelpdeskService`: armazenamento original em memória; tentativas inválidas de abertura não consomem identificadores.
- `PoliticaSla`: calendário de dias úteis e vencimentos.
- `RegistroEvento`: registro de auditoria imutável.
- `CentralAtendimento`: operações, filtros, paginação e métricas.
- `CsvChamados`: exportação segura e leitura validada.
- `RelatorioHelpdesk`: relatório Markdown operacional.
- `src/test/java`: testes JUnit 5 para regras de negócio e limites.

## Limitações e próximos passos

Esta implementação utiliza armazenamento **em memória**, sem banco de dados. A API HTTP abaixo lê apenas dados fictícios e não abre nem altera chamados. Reiniciar o processo elimina os chamados; o CSV serve como relatório, não como mecanismo de restauração. O parser valida o formato do CSV, mas não reconstrói objetos de domínio automaticamente. Não armazene informações sensíveis nas notas de exemplo.

O objetivo da expansão é adicionar funcionalidades e testes úteis, sem inflar o código artificialmente. As alterações devem ser revisadas por PR, sem merge automático na `main`.

## Prazos próximos no relatório Markdown

O relatório `RelatorioHelpdesk.markdown(central, hoje)` passou a incluir uma seção de **vencimentos nos próximos dois dias corridos**, além da lista de chamados que já estão vencidos. A visualização omite chamados resolvidos, ordena por prazo, escapa os títulos, categorias e nomes, incluindo a sintaxe explícita de links e imagens Markdown e limita a exibição a 200 linhas, informando quando há mais registros. O cálculo de prazo continua seguindo a política de SLA em dias úteis; a janela de alerta é expressa em **dias corridos**. Novos testes verificam exclusão de chamados vencidos ou resolvidos e a formatação segura. Controles C0/C1 (exceto CR/LF, substituídos por espaço), separadores U+2028/U+2029 e controles explícitos de direcionalidade são exibidos como códigos U+XXXX. Texto RTL normal, acentos e emoji com ZWJ são preservados; essa proteção vale para o relatório Markdown, não altera os registros nem substitui revisão antes de compartilhar.

## Documentação para manutenção

O [guia de validação](docs/GUIA_DE_VALIDACAO.md) contém testes de regressão, pontos críticos e critérios para revisar a próxima alteração.

## Código e roteiro de estudo

Como testaria a diferença entre um chamado vencido e um chamado encerrado no prazo? O [guia de engenharia reversa](docs/ENGENHARIA_REVERSA.md) reúne o mapa dos módulos e uma pergunta técnica baseada no projeto.

Mantido por [João Junior](https://github.com/juniordev830).

Para consultar apenas contagens, use `RelatorioHelpdesk.markdownResumo(central, hoje)`. Este formato inclui total, situação, vencidos, quantidade de próximos vencimentos (dois dias corridos) e prioridades fixas, sem IDs, títulos, categorias, responsáveis, descrições, notas, etiquetas ou eventos individuais. Não altera chamados. A visão detalhada continua disponível e contém informações que podem ser privadas; mesmo o resumo pode revelar contagens de grupos pequenos. Revise o conteúdo antes de compartilhá-lo.

Os dois relatórios mantêm o monitor da central durante a leitura de seus indicadores e seções para evitar inconsistências com mutações concorrentes da mesma instância. O relatório detalhado também neutraliza a sintaxe explícita de imagens, links e formatação presente nos campos livres. Visualizadores com extensões próprias podem transformar texto de URL em link automaticamente; não se trata de um sanitizador universal de HTML.

### Planejamento de prazos por prioridade

Chame `central.resumoPrazos(hoje, 7)` para obter as quatro prioridades, inclusive as vazias, em um mapa imutável. Cada registro contém contagens disjuntas dos chamados pendentes: vencidos (antes de hoje), hoje, próximos (amanhã até o último dia da janela, inclusive) e posteriores. A janela usa dias corridos, de 0 a 365; zero deixa a faixa próximos vazia. Chamados resolvidos ficam fora. A data classifica os prazos do estado atual, não reconstrói o passado.

`RelatorioHelpdesk.markdownPrazos(central, hoje, 7)` produz uma tabela com as mesmas contagens, sem nomes, IDs, categorias ou notas. Não altera o serviço nem os eventos. Contagens de grupos pequenos ainda podem revelar informação; revise antes de compartilhar.


### Fluxo de chamados em um intervalo

`central.resumoFluxo(inicio, fim)`, com limites `Instant` inclusivos, conta eventos de abertura e resolução reais nesse intervalo. Um chamado aberto antes do início pode contribuir apenas para resoluções; notas, atribuições e repetição de uma resolução idempotente não contam. O resultado é imutável, inclusive quando vazio. Intervalos invertidos ou limites nulos são rejeitados.

`RelatorioHelpdesk.markdownFluxo(central, inicio, fim)` apresenta as duas contagens para compartilhamento sem autores, títulos, IDs ou notas. Exemplo local: `examples/PrimeiroChamado.java`. Não reconstrói estoque histórico, não mede produtividade individual e contagens pequenas não garantem anonimato. Nenhum dado é alterado.

### Situação histórica por instante

`central.resumoSituacaoEm(referencia)` retorna contagens de chamados abertos,
em atendimento e resolvidos conforme os eventos registrados até o instante inclusivo.
Chamados abertos depois da referência ficam de fora; atribuições e resoluções no
mesmo instante são interpretadas na ordem de registro. Notas, etiquetas e categorias
não mudam os estados. A consulta não altera dados e usa apenas o histórico em memória.

`RelatorioHelpdesk.markdownSituacaoEm(central, referencia)` exibe as três contagens
sem títulos, autores, IDs ou notas. Referências nulas são rejeitadas; um histórico
vazio retorna zeros. Não é uma previsão, não recupera dados perdidos e não mede
produtividade individual; contagens pequenas podem revelar informações.
