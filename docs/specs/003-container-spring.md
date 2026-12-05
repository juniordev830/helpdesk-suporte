# 003: executar a API Spring em contêiner de demonstração

## Objetivo e critérios

1. O Dockerfile copia somente o JAR Spring de demonstração já compilado.
   A base Java 17 é oficial e fixada por digest; o processo roda sem root.
2. A API escuta em 8080 dentro do contêiner; os exemplos e o teste só
   publicam a porta na interface de loopback do host. A execução do
   JAR fora do contêiner continua limitada a loopback por padrão.
3. Na CI, a imagem é construída e executada em runner descartável.
   O teste verifica usuário, interface publicada, o resultado da amostra
   padrão, o resultado para 2026-01-07 e HTTP 400 para data inválida.
   O contêiner de teste é removido ao final, inclusive quando o teste falha.
4. As verificações Java e Angular continuam. Não há publicação de imagem,
   serviço público, credenciais, armazenamento persistente ou produção.

## Comandos e limites

`mvn -B clean package` prepara o JAR. Com Docker e Python 3, execute
`bash scripts/testar-container-demo.sh` para construir a imagem e testar a API.
O Dockerfile é da **API**; o painel Angular mantém os comandos da spec 002.
A imagem não adota autenticação ou política de rede para produção.
