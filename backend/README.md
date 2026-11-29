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

### Build do backend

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
