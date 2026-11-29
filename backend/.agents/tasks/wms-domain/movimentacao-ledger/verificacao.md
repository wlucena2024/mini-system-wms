# Verificação — Log de Movimentação de Estoque agrupado por transação

Iteração: primeira (não existia `review.json`). Implementação feita do zero seguindo o `plan.md`.

## Ambiente
- `JAVA_HOME` forçado para o JDK 21 (o `java` default do shell é Java 8).
- PowerShell: comandos encadeados com `;` (nunca `&&`).
- Diretório: `c:\mini-system-wms\backend`.

## Comando de build exato rodado
```powershell
$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q -DskipTests clean compile
```
Resultado: **compilou limpo** (exit code 0, sem erros nem warnings na saída).

### Observação sobre o `clean` (resolvida)
Nas primeiras tentativas o goal `clean` falhou com:
`Failed to delete C:\mini-system-wms\backend\target\mini-system-wms-dev.jar`
porque havia um processo Quarkus (`java`, dev mode) rodando e segurando o jar de saída.
Isso NÃO era um problema de código — o goal `compile` isolado já compilava limpo (exit 0)
nesse momento. Após o processo dev ser encerrado, o `clean compile` completo rodou
limpo (exit 0). Nenhum processo da aplicação foi finalizado pela tarefa.

## Testes unitários (gate obrigatório; sem banco)
```powershell
$env:JAVA_HOME="C:\Program Files\Java\jdk-21.0.11"; .\mvnw.cmd -q test "-Dtest=MovimentacaoTransacaoIdTest,MovimentacaoEstoqueServiceTest"
```
Resultado: **passou** (exit code 0).
- `MovimentacaoTransacaoIdTest` (novo): verifica (a) o mesmo `transacaoId` preservado em
  todas as movimentações de uma operação via a nova sobrecarga; (b) as assinaturas antigas
  gerando um `transacaoId` não-nulo e distinto por chamada.
- `MovimentacaoEstoqueServiceTest` (existente): continua passando com as assinaturas antigas
  (invariante de saldo e locks intactos).

Obs.: os testes de integração (`WmsResourceTest`) são pulados sem PostgreSQL acessível
(`@EnabledIf`), conforme o plano — não fazem parte do gate.

## O que foi implementado (resumo)
1. `MovimentacaoEstoque`: campo `transacaoId` (UUID, `nullable=false`, `columnDefinition="uuid"`),
   índice `idx_mov_transacao` em `transacao_id` via `@Table(indexes=...)`.
2. `MovimentacaoEstoqueService`: 4 novas sobrecargas recebendo `UUID transacaoId`
   (registrarEntrada/registrarReserva/registrarSaida/liberarReserva); as 4 assinaturas antigas
   delegam gerando um UUID próprio; o helper `gravar` grava o `transacaoId`. Invariante de saldo
   e `alertaService.avaliar(...)` permanecem na versão nova; `lockProdutos` inalterado.
3. Propagação de um único `transacaoId` por operação:
   - `RecebimentoService.aplicarConfirmacao` (ENTRADAs) e `cancelar` (SAIDAs compensatórias, id novo).
   - `PedidoService.criar` (RESERVA/SAIDA) e `cancelar` (LIBERACAO_RESERVA/ENTRADA, id novo).
   - `ExpedicaoService.expedir` (LIBERACAO_RESERVA+SAIDA) e `cancelar` (ENTRADA/RESERVA, id novo).
4. `MovimentacaoEstoqueRepository`: `buscar(tipo, produtoId, transacaoId, inicio, fim, origemTipo)`
   (filtros opcionais, `dataHora desc`; `inicio`→`atStartOfDay()`, `fim`→`plusDays(1).atStartOfDay()`)
   e `listarPorTransacao(transacaoId)`.
5. `MovimentacaoResponse` (record) em `api/dto/movimentacao/` com `from(...)` e guarda de nulo no produto.
6. `MovimentacaoResource` em `/api/movimentacoes`: `GET` com filtros + `GET /{transacaoId}`,
   anotados com `@Tag("Movimentações")` e `@Operation`.

## Confirmação item 3 (tela de Estoque)
Nenhum endpoint novo de saldo foi criado: `GET /api/produtos` (via `ProdutoResponse`) já retorna
`saldoFisico`, `saldoReservado`, `saldoDisponivel` e `estoqueMinimo`. Nada alterado nos contratos
existentes além do aditivo `transacaoId` (exposto apenas no novo `MovimentacaoResponse`).
