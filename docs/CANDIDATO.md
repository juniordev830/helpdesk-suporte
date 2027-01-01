# Candidato interno de fontes 1.0.0-SNAPSHOT

Este é um pacote para revisão e testes locais, não uma versão comercial
publicada. O projeto não declara licença autoral; a autorização de
redistribuição e os avisos das dependências ainda precisam ser resolvidos.

Requisitos: Python 3, JDK 17 ou superior; Maven 3.9 ou superior para a API
Spring Boot, Node.js 22.22.3+ da série 22 e npm para o painel. Docker é
opcional para o teste em contêiner.

Na raiz de um checkout confiável:

```sh
python3 scripts/package_candidate.py /tmp/helpdesk-source.zip
python3 scripts/test_candidate.py
```

O script cria somente um destino novo, sem substituir arquivos/links
existentes. Use diretório de saída próprio e preserve cópias anteriores.
Uma lista explícita inclui fontes, documentação, lockfile, especificações,
testes e configurações; exclui arquivos locais (segredos, dados e saídas
de build), histórico Git e bibliotecas/binários instalados. Não há dados
de clientes. O manifesto SHA-256 descreve cada entrada; metadados fixos,
ordem estável e ZIP sem compressão permitem reconstituir bytes idênticos.
O ZIP não é assinado digitalmente; confira a origem e o SHA-256 por um
canal confiável, não só o manifesto interno. O gerador pressupõe uma árvore
de fontes confiável e estável durante a leitura. Rejeita links simbólicos e
arquivos com múltiplos hard links. Cada fonte é limitada a 2 MiB,
inclusive durante a leitura. Compara identidade, número de links,
tamanho e data de modificação entre caminho e descritor; verifica
mudanças no modo e nas datas antes e depois da leitura e revalida
todas as fontes já coletadas antes de criar o destino. No Windows,
compara data de criação entre APIs quando disponível e ctime dentro
de cada API. Alterações detectadas cancelam a coleta. O ZIP é criado com permissão de no máximo 0600 em
POSIX; em outros sistemas, a pasta deve ter controles de acesso adequados.
Uma falha de escrita remove o candidato incompleto quando a identidade
ainda corresponde ao arquivo criado, sem alterar uma versão anterior
ou uma substituição identificada. Não é um snapshot imutável de uma
árvore sob modificação concorrente.

O teste cria duas cópias idênticas e uma terceira a partir da extração,
valida o manifesto, comprova que arquivos locais não listados não entram
no pacote, recusa sobrescritas e fontes ausentes, simbólicas ou com aliases, verifica
limite exato e acima de 2 MiB, crescimento durante a leitura, alterações de
mesmo tamanho e de fonte já lida, permissões privadas e limpeza após falha, e compila a
biblioteca Java do pacote extraído sem dependências de terceiros. Executa
`PrimeiroChamado.java` com um JAR da biblioteca e confere as quatro linhas
de saída da amostra fictícia.

## Validação do pacote extraído

Para conferir também a API Spring Boot e o painel no pacote:

```sh
mkdir /tmp/helpdesk-source
python3 -m zipfile -e /tmp/helpdesk-source.zip /tmp/helpdesk-source
cd /tmp/helpdesk-source
mvn -B package
python3 scripts/verificar_runtime.py target/helpdesk-suporte-1.0.0-SNAPSHOT-demo.jar
java --class-path target/helpdesk-suporte-1.0.0-SNAPSHOT.jar examples/PrimeiroChamado.java
```

Siga as instruções [do painel](../README.md#painel-angular-de-demonstração)
para compilar e executar os testes de navegador com o JAR extraído já compilado.
O CI repete a compilação/testes Java, o exemplo, build/E2E do painel e o
smoke do contêiner a partir de extrações limpas; valida ainda que o
inventário Git corresponde à allowlist. Dependências são obtidas
separadamente pelo Maven/npm; o ZIP garante reprodução dos **arquivos de
fonte**, não identidade dos binários entre versões de ferramentas.

## Reversão e limites

Em caso de regressão, reconstrua o checkout anterior (ou um ZIP anterior
conferido) com as versões de ferramentas documentadas. Não sobrescreva
pacote anterior e não use arquivos externos não confiáveis. O núcleo
continua em memória; CSV e relatório são exportações, não backup
restaurável de chamados. A API/painel só leem dados fictícios; sem
autenticação, persistência, serviço público ou distribuição autorizada.
