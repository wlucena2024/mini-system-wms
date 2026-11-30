# mini-system-wms

This project uses Quarkus, the Supersonic Subatomic Java Framework.

If you want to learn more about Quarkus, please visit its website: <https://quarkus.io/>.

## Running the application in dev mode

You can run your application in dev mode that enables live coding using:

```shell script
./mvnw quarkus:dev
```

> **_NOTE:_**  Quarkus now ships with a Dev UI, which is available in dev mode only at <http://localhost:8080/q/dev/>.

## Packaging and running the application

### Isolamento de dados por unidade

O PostgreSQL limita os dados operacionais ao armazém ou à loja autenticada. A migração `db/003-isolamento-por-unidade.sql` é obrigatória e deve rodar, após a criação das tabelas, com o usuário comum da aplicação, sem `SUPERUSER` ou `BYPASSRLS`.

Para atualizar um banco com registros operacionais, faça um backup e confirme a unidade proprietária do conjunto legado antes de executar a migração. O script atribui todos os dados operacionais anteriores ao ID informado e aborta se houver dados sem um proprietário informado.

```shell
psql -h <host> -U <usuario-da-aplicacao> -d <banco> -v unidade_legado=<id-confirmado> -f db/003-isolamento-por-unidade.sql
```

Em um banco novo e vazio, omita `-v unidade_legado=<id-confirmado>`. Depois da migração, inicie ou reinicie a versão atual do backend. Somente requisições operacionais com uma unidade autenticada podem consultar ou gravar dados dessas tabelas.

Para habilitar a redefinição de senhas em implantações com geração automática de esquema desativada, aplique também `db/004-troca-de-senha.sql` antes de iniciar o backend.

### Administração e segundo fator

Aplique `db/005-administracao-segura.sql` no banco antes de atualizar o backend. O histórico registra ações após a atualização e preserva a identificação da unidade mesmo quando ela é excluída. Senhas e códigos ficam fora do histórico.

Aplique `db/006-gestao-de-usuarios-da-unidade.sql` para habilitar a delegação operacional. A gestão fica limitada à unidade do supervisor; o titular pode delegar a operadores, que passam a administrar as contas operacionais comuns da unidade.

Aplique `db/007-permissoes-de-telas.sql` para configurar as telas de cada operador. As contas anteriores mantêm a configuração legada até serem revisadas. Nas novas contas, o supervisor titular ou o MASTER precisa selecionar as telas no cadastro. Uma alteração de acesso invalida a sessão anterior do operador.

No primeiro login MASTER após a atualização, cadastre a chave exibida em um aplicativo autenticador baseado em tempo. Após ativar, guarde os oito códigos de recuperação de uso único. Sessões MASTER anteriores à atualização precisam de um novo login.

Defina `WMS_MFA_KEY` como uma chave aleatória de pelo menos 32 caracteres e mantenha-a estável nas implantações. Sem essa configuração, a aplicação deriva a chave de cifra de `WMS_JWT_SECRET`. Perder a chave de cifra impede a leitura dos segredos previamente registrados.

### Homologação do MVP

Aplique `db/014-integridade-estoque-inventario.sql` após as migrações anteriores. O banco rejeita a migração se encontrar saldo físico abaixo da reserva. Investigue e reconcilie os produtos envolvidos antes de aplicar novamente. Em um banco de desenvolvimento vazio, a criação inicial das tabelas pelo Hibernate é uma etapa explícita com `WMS_DB_GENERATION=update`. Reinicie com `WMS_DB_GENERATION=none` e execute as migrações versionadas antes de testar.

Use a conta proprietária para migrar e a conta de execução para consultar e gravar. Conceda à conta de execução acesso às tabelas e sequências de que precisa, incluindo as que a migração 014 cria. Mantenha a conta de execução sem propriedade das tabelas, `SUPERUSER`, `BYPASSRLS` ou permissão para criar esquemas. Valide `GET /q/health/ready` antes de liberar tráfego.

Gere o frontend com `npm run build`. Em produção, o build usa a mesma origem do navegador por padrão. Sirva `frontend/dist` com HTTPS e fallback de navegação para `index.html`, encaminhando `/api/` ao Quarkus. Em hospedagens separadas, defina `VITE_API_BASE_URL` no build e `WMS_CORS_ORIGINS` no backend. No proxy, limite tentativas de login e reautorização e restrinja o OpenAPI e as rotas de monitoramento. Configure `WMS_DB_PASSWORD`, `WMS_JWT_SECRET` e `WMS_MFA_KEY` no ambiente de produção. No primeiro acesso, configure o MFA do MASTER com as credenciais de provisionamento.

Antes da migração, gere um backup em formato custom com `pg_dump -Fc` usando uma conta de backup que enxergue todas as unidades. Restaure com `pg_restore --exit-on-error` em outro banco. Compare quantidade de registros por unidade, confirme a presença das políticas e confira um saldo com o histórico de movimentações. Valide no celular o recebimento divergente, a repetição de uma requisição de leitura e a saída parcial, com dois operadores usando a mesma unidade.

### Preço de venda e custo de estoque

Após a migração 014, aplique `db/015-preco-venda-e-custo.sql`. O preço de venda existente continua no cadastro e os valores dos documentos antigos são preservados. Para saldos legados com notas confirmadas, a média ponderada das notas fornece a estimativa inicial. Um saldo sem histórico de custo permanece sem avaliação. Custos novos são informados por unidade base e atualizam a média ponderada pelo saldo físico na confirmação.

Ao reabrir uma nota com custo já rastreado, a entrada é revertida pelo custo da nota quando ainda não houve saída física posterior e a subtração preserva o saldo de custo. Se houve consumo ou o custo histórico não foi registrado na movimentação, o estorno retira a quantidade pelo custo médio disponível naquele momento. Os custos dos movimentos novos são gravados junto com o histórico.

### Checkout de volumes

Aplique `db/016-checkout-volumes.sql` depois da migração 015 e conceda à conta de execução acesso às novas tabelas e à sequência de volumes. O checkout é obrigatório no armazém. Na loja, fica disponível em **Configurações › Setup técnico › Estratégias › Expedição**. Pedidos que já têm volumes continuam a exigir a expedição por volumes mesmo se a opção da loja for desativada.

No coletor, conclua a separação, abra **Checkout**, crie um volume para cada embalagem física e confira os produtos dentro dele. O checkout só é concluído quando todos os produtos do pedido forem alocados e todos os volumes tiverem conteúdo. Imprima as etiquetas Code 39 e leia uma por volume na expedição. O mesmo código identifica o volume durante todo o fluxo. Reabrir o checkout ou a expedição invalida as leituras anteriores.

Depois da migração 016, aplique `db/017-checkout-caixas-e-expedicao.sql`. No modo automático, leia o GTIN da embalagem cadastrada para criar um volume por caixa fechada. A leitura da unidade base entra no volume de unidades soltas selecionado. Use **Transferir caixa do volume atual** para corrigir uma caixa já contabilizada junto com unidades soltas. A conclusão do checkout cria uma expedição pendente se o pedido ainda não tiver uma vinculada.

### Empacotamento

The application can be packaged using:

```shell script
./mvnw package
```

It produces the `quarkus-run.jar` file in the `target/quarkus-app/` directory.
Be aware that it’s not an _über-jar_ as the dependencies are copied into the `target/quarkus-app/lib/` directory.

The application is now runnable using `java -jar target/quarkus-app/quarkus-run.jar`.

If you want to build an _über-jar_, execute the following command:

```shell script
./mvnw package -Dquarkus.package.jar.type=uber-jar
```

The application, packaged as an _über-jar_, is now runnable using `java -jar target/*-runner.jar`.

## Creating a native executable

You can create a native executable using:

```shell script
./mvnw package -Dnative
```

Or, if you don't have GraalVM installed, you can run the native executable build in a container using:

```shell script
./mvnw package -Dnative -Dquarkus.native.container-build=true
```

You can then execute your native executable with: `./target/mini-system-wms-1.0.0-SNAPSHOT-runner`

If you want to learn more about building native executables, please consult <https://quarkus.io/guides/maven-tooling>.

## Related Guides

- REST ([guide](https://quarkus.io/guides/rest)): A Jakarta REST implementation utilizing build time processing and Vert.x. This extension is not compatible with the quarkus-resteasy extension, or any of the extensions that depend on it.
- REST Jackson ([guide](https://quarkus.io/guides/rest#json-serialisation)): Jackson serialization support for Quarkus REST. This extension is not compatible with the quarkus-resteasy extension, or any of the extensions that depend on it
- Hibernate ORM with Panache ([guide](https://quarkus.io/guides/hibernate-orm-panache)): Simplify your persistence code for Hibernate ORM via the active record or the repository pattern
- JDBC Driver - PostgreSQL ([guide](https://quarkus.io/guides/datasource)): Connect to the PostgreSQL database via JDBC

## Provided Code

### Hibernate ORM

Create your first JPA entity

[Related guide section...](https://quarkus.io/guides/hibernate-orm)


[Related Hibernate with Panache section...](https://quarkus.io/guides/hibernate-orm-panache)


### REST

Easily start your REST Web Services

[Related guide section...](https://quarkus.io/guides/getting-started-reactive#reactive-jax-rs-resources)
