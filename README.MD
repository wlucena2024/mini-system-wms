<h1 align="center">
  <img src="docs/pontewms-cover.jpg" alt="PonteWMS" width="100%">
</h1>

<p align="center"><strong>Gestão de armazéns e lojas, do recebimento à expedição.</strong></p>

<p align="center">
  <a href="#como-rodar-localmente"><strong>Rodar localmente</strong></a> &nbsp;·&nbsp;
  <a href="#funcionalidades">Funcionalidades</a> &nbsp;·&nbsp;
  <a href="#primeiro-acesso">Primeiro acesso</a> &nbsp;·&nbsp;
  <a href="#links-do-projeto">Documentação</a>
</p>

## Funcionalidades

O painel web atende à supervisão e à administração. No portal do coletor, a equipe faz a leitura de produtos e volumes durante a conferência, a separação, o checkout e a expedição.

### Recebimento e estoque

- **Recebimento** · Previsões de chegada, importação de XML da NF-e para rascunho, conferência pelo coletor, registro de divergências e entrada no estoque com custo médio. Em armazéns, a confirmação abre tarefas de armazenagem.
- **Estoque** · Carga inicial por CSV, saldos físico, reservado e disponível, histórico de movimentações, etiquetas de posição e lote, reposição interna, inventário cíclico e recontagem cega no coletor.
- **Conciliação** · Comparação do saldo físico com uma planilha do ERP, por SKU ou lote, com exportação das diferenças.
- **Lotes e validade** · Rastreabilidade de entradas, reservas, saídas e transferências, com alertas de validade, bloqueio e liberação de lotes e realocação de reservas com histórico.

### Pedidos e distribuição

- **Pedidos** · Cadastro manual e importação CSV, reservas, fila de separação com prioridade e ondas com roteiro por posição e conferência da caixa de cada pedido.
- **Expedição** · Checkout de volumes, impressão de etiquetas, registro de faturamento e conferência de saída. Armazéns usam checkout por volumes. Lojas podem operar com venda de balcão, conferência de itens ou checkout, conforme o canal e a configuração.
- **Transferências e entregas** · Sugestões de reposição, recebimentos parciais de transferências, devoluções e avarias em quarentena, conferência de carregamento, romaneio, rastreio e fila de pendências de transporte.
- **Portaria e portal do cliente** · Agenda de docas, check-in de veículos, códigos de rastreio por sequência, comprovantes por pedido e solicitação de devoluções pelo cliente.

### Gestão e integrações

- **Cadastros** · Produtos e SKUs, unidades de medida, embalagens, códigos GTIN, clientes, fornecedores e transportadoras.
- **Painéis e alertas** · Indicadores de pedidos, estoque, finanças e operação, metas mensais por área, Central de Alertas e estratégias por unidade.
- **Administração** · Gestão de armazéns, lojas, supervisores e operadores, permissões por tela e histórico administrativo. A conta MASTER usa autenticação em dois fatores e o PostgreSQL aplica isolamento de dados por unidade com RLS.
- **Integrações** · API para ERPs e intermediadores, credenciais por unidade e escopo, operações idempotentes e envio de eventos HTTP com logs e novas tentativas.

## Requisitos para desenvolvimento local

| Dependência | Versão ou requisito |
| --- | --- |
| Java | **JDK 21** com `JAVA_HOME` apontando para o JDK e `java` no `PATH`. O backend usa Quarkus 3 e Hibernate ORM com Panache. |
| Maven | O Wrapper incluído usa **Maven 3.9.12**. Quem já tem essa versão instalada pode usar `mvn` no lugar do Wrapper. |
| Node.js e npm | Use **Node.js 22.20+ na linha 22** ou **24.12+ na linha 24**, com o npm incluído. O frontend usa React 18, TypeScript e Vite 5. |
| PostgreSQL | **PostgreSQL 17** é a versão de referência do projeto. O serviço precisa estar acessível e o cliente `psql` deve estar no `PATH`. |
| Navegador | Navegador atualizado. Para configurar o primeiro acesso MASTER, use um aplicativo autenticador compatível com TOTP. |

O primeiro uso do Maven Wrapper e o `npm ci` precisam de acesso aos repositórios de dependências se os pacotes ainda estiverem fora do cache local.

## Como rodar localmente

Os comandos abaixo usam PowerShell e partem da raiz do repositório. No Linux e no macOS, os executáveis correspondentes são `./mvnw` e `npm`.

### 1. Criar um banco local vazio

Inicie o PostgreSQL e abra o `psql` com uma conta administrativa local. O exemplo usa a porta padrão `5432` e a conta `postgres`.

```powershell
psql -X -h localhost -U postgres -d postgres
```

No prompt do `psql`, crie o usuário comum da aplicação, defina a senha e crie o banco. Se `wms_user` já existir, reutilize-o desde que seja uma conta comum, sem `SUPERUSER` ou `BYPASSRLS`. Use um banco vazio para a instalação inicial.

```sql
CREATE ROLE wms_user LOGIN NOSUPERUSER NOBYPASSRLS;
\password wms_user
CREATE DATABASE wms_db OWNER wms_user;
\q
```

### 2. Criar as tabelas base com o Quarkus

No primeiro terminal, entre em `backend` e configure a conexão e a senha inicial do MASTER. Use uma senha de pelo menos oito caracteres para essa conta.

```powershell
cd backend
$env:WMS_DB_URL = 'jdbc:postgresql://localhost:5432/wms_db'
$env:WMS_DB_USER = 'wms_user'
$env:WMS_DB_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Senha do banco' -AsSecureString)).Password
$env:WMS_MASTER_PASSWORD = [System.Net.NetworkCredential]::new('', (Read-Host 'Senha inicial do MASTER' -AsSecureString)).Password
$env:WMS_DB_GENERATION = 'update'
.\mvnw.cmd quarkus:dev
```

Aguarde a inicialização e pare o backend com `Ctrl+C`. Essa primeira execução cria as tabelas mapeadas pelo Hibernate e provisiona a conta `master`. `WMS_MASTER_LOGIN` permite escolher outro login antes da criação da conta. Se o Wrapper falhar, use `mvn quarkus:dev` com o Maven 3.9.12 no `PATH`.

### 3. Aplicar as migrações e iniciar a API

No mesmo terminal, ainda em `backend`, execute as migrações numeradas em ordem crescente. O `psql` pedirá a senha de `wms_user`.

```powershell
$migracoes = Get-ChildItem .\db -File -Filter '*.sql' |
    Where-Object Name -Match '^\d{3}-' |
    Sort-Object Name
$arquivos = foreach ($migracao in $migracoes) {
    '-f'
    $migracao.FullName
}
psql -X -h localhost -U $env:WMS_DB_USER -d wms_db -v ON_ERROR_STOP=1 @arquivos
if ($LASTEXITCODE -ne 0) { throw 'Falha ao aplicar as migrações do banco.' }

$env:WMS_DB_GENERATION = 'none'
.\mvnw.cmd quarkus:dev
```

Em outro terminal, confirme que a API encontra o esquema migrado e retorna `UP`.

```powershell
Invoke-RestMethod http://localhost:8080/q/health/ready
```

Para atualizar um banco que já tem dados, confira as migrações já aplicadas e as instruções de atualização do backend antes de executar os scripts pendentes. [Guia de migrações e implantação](backend/README.md)

### 4. Iniciar o frontend

No segundo terminal, a partir da raiz do repositório, instale as dependências e inicie o Vite.

```powershell
cd frontend
npm.cmd ci
npm.cmd run dev
```

O frontend usa `http://localhost:8080` como endereço da API em desenvolvimento. Se mudar a porta do backend por `WMS_HTTP_PORT`, atualize `VITE_API_BASE_URL` em [frontend/.env](frontend/.env) e reinicie o Vite.

## Primeiro acesso

| Ambiente | O que fazer no primeiro acesso |
| --- | --- |
| [Administração geral](http://localhost:5173/admin/login) | Entre como MASTER com a senha definida na primeira inicialização do backend. Configure o segundo fator, guarde os códigos de recuperação e cadastre a unidade com seu supervisor. |
| [Painel operacional](http://localhost:5173/login) | Entre como supervisor, cadastre unidades de medida e posições e, se precisar, use **Produtos → Carga inicial CSV** para carregar produtos e saldos. |
| [Portal do coletor](http://localhost:5173/coletor/entrar) | Entre com um operador autorizado para conferir, armazenar, repor ou separar. Uma leitura pendente pode ser reenviada com a mesma chave após reconectar. |

## Testes, build e implantação

| Tarefa | Diretório | Comando ou destino |
| --- | --- | --- |
| Rodar os testes do backend | `backend/` | `.\mvnw.cmd test` usando um banco de teste separado, com o esquema migrado e as variáveis `WMS_DB_*` apontando para ele. |
| Empacotar o backend | `backend/` | `.\mvnw.cmd '-DskipTests' package` gera `target/quarkus-app/`. |
| Executar o backend empacotado | `backend/` | `java -jar target/quarkus-app/quarkus-run.jar` com o banco migrado e as variáveis de produção definidas. |
| Gerar o frontend | `frontend/` | `npm.cmd run build` gera `dist/`. |
| Consultar a API em desenvolvimento | Navegador | [Swagger UI](http://localhost:8080/q/swagger-ui) ou [OpenAPI](http://localhost:8080/q/openapi). |

Em produção, sirva `frontend/dist` por HTTPS com fallback para `index.html` e encaminhe `/api/` para o Quarkus. O build usa a mesma origem do frontend por padrão. Para separar as origens, defina `VITE_API_BASE_URL` antes do build e configure `WMS_CORS_ORIGINS` no backend. Defina `WMS_DB_PASSWORD`, `WMS_JWT_SECRET` e chaves estáveis para MFA e integrações (`WMS_MFA_KEY` e `WMS_INTEGRACAO_KEY`). Use pelo menos 32 caracteres no segredo JWT e nas duas chaves. Em uma instalação nova, defina também `WMS_MASTER_PASSWORD`. [Configuração e implantação do backend](backend/README.md)

## Links do projeto

| Onde encontrar | Conteúdo |
| --- | --- |
| [`backend/`](backend/) | API Java, regras de negócio e testes automatizados. |
| [`backend/db/`](backend/db/) | Inicialização do banco e migrações SQL versionadas. |
| [`frontend/`](frontend/) | Painel administrativo, painel operacional e portal do coletor. |
| [Guia do backend](backend/README.md) | Detalhes de migrações, configuração e implantação. |
| [Contrato do frontend](frontend-contract.md) | Rotas e formatos usados pelo frontend para consumir a API. |
| [OpenAPI das integrações](backend/src/main/resources/integracao/swagger.json) | Operações de entrada e eventos HTTP. No sistema, acesse **Configurações → Integrações → Documentação da API**. |
