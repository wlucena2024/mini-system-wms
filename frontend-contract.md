# Contrato REST — Mini System WMS (backend Quarkus)

Base URL do backend: `http://localhost:8080` (configurável). Todos os endpoints sob `/api`.
Content-Type JSON em quase tudo; exceção: import CSV usa `text/csv`.
Swagger UI: `/q/swagger-ui`. OpenAPI: `/q/openapi`.

Erros seguem um corpo consistente `ErrorResponse`:
```json
{ "status": 404, "message": "texto", "timestamp": "ISO-8601", "violations": [ { "field": "campo", "message": "msg" } ] }
```
(`violations` presente em erros de validação 422; 404 não encontrado; 409 conflito; 422 regra de negócio/saldo insuficiente.)

## Enums
- `TipoPedido`: `FISICO` | `VIRTUAL`
- `StatusPedido`: `RESERVADO` | `BAIXADO` | `EXPEDIDO` | `CANCELADO` (não existe ABERTO)
- `StatusRecebimento`: `RASCUNHO` | `CONFIRMADO` | `CANCELADO`
- `StatusExpedicao`: `PENDENTE` | `EXPEDIDO` | `CANCELADO`
- `ModoBaixa`: `RESERVA` | `BAIXA_DIRETA`

---

## Unidades de Medida — `/api/unidades`
- `GET /api/unidades` -> `UnidadeResponse[]`
- `GET /api/unidades/{id}` -> `UnidadeResponse`
- `POST /api/unidades` body `CadastroUnidadeRequest` -> 201 `UnidadeResponse`
- `PUT /api/unidades/{id}` body `CadastroUnidadeRequest` -> `UnidadeResponse`
- `DELETE /api/unidades/{id}` -> 204 (exclusão lógica: ativo=false)

`CadastroUnidadeRequest`: `{ sigla: string (<=10, obrigatório), descricao?: string, ativo?: boolean (default true) }`
`UnidadeResponse`: `{ id: number, sigla: string, descricao: string|null, ativo: boolean }`

## Produtos — `/api/produtos`
- `GET /api/produtos?ativo={true|false}` (filtro opcional) -> `ProdutoResponse[]`
- `GET /api/produtos/{id}` -> `ProdutoResponse`
- `POST /api/produtos` body `CadastroProdutoRequest` -> 201 `ProdutoResponse`
- `PUT /api/produtos/{id}` body `CadastroProdutoRequest` -> `ProdutoResponse`
- `DELETE /api/produtos/{id}` -> 204 (exclusão lógica)

`CadastroProdutoRequest`: `{ codigo: string (obrigatório), nome: string (obrigatório), descricao?: string, unidadeMedidaId: number (obrigatório), estoqueMinimo?: number|null (>=0; se null usa padrão da estratégia) }`
`ProdutoResponse`: `{ id, codigo, nome, descricao, unidadeMedidaId, unidadeSigla, estoqueMinimo, saldoFisico, saldoReservado, saldoDisponivel, ativo }` (saldos read-only; saldoDisponivel = saldoFisico - saldoReservado)

## Recebimentos — `/api/recebimentos`
- `GET /api/recebimentos` -> `RecebimentoResponse[]`
- `GET /api/recebimentos/{id}` -> `RecebimentoResponse`
- `POST /api/recebimentos` body `CadastroRecebimentoRequest` -> 201 `RecebimentoResponse` (auto-confirma se estratégia ativa)
- `POST /api/recebimentos/{id}/confirmar` -> `RecebimentoResponse` (gera ENTRADA, eleva saldo físico)
- `POST /api/recebimentos/{id}/cancelar` -> `RecebimentoResponse` (SAIDA compensatória se já confirmado)

`CadastroRecebimentoRequest`: `{ fornecedor?: string, data?: string(LocalDate yyyy-MM-dd), itens: [{ produtoId: number, quantidade: number>0 }] (não vazio) }`
`RecebimentoResponse`: `{ id, fornecedor, data, status: StatusRecebimento, itens: [{ id, produtoId, produtoCodigo, quantidade }] }`

## Pedidos — `/api/pedidos`
- `POST /api/pedidos` body `CadastroPedidoRequest` -> 201 `PedidoResponse` (numeração e modoBaixa vêm da estratégia)
- `GET /api/pedidos?tipo={FISICO|VIRTUAL}&inicio={date}&fim={date}` (filtros opcionais) -> `PedidoResponse[]`
- `GET /api/pedidos/{id}` -> `PedidoResponse`
- `POST /api/pedidos/{id}/cancelar` -> `PedidoResponse` (compensação de estoque conforme modo)
- `POST /api/pedidos/importar-csv?tipo={FISICO|VIRTUAL}&cliente={}&plataforma={}` com `Content-Type: text/csv`, body = CSV cru (linhas `codigoProduto,quantidade`). `tipo` obrigatório -> 422 uniforme se ausente/inválido. Sucesso 201 `ImportarCsvResult`; falha 422 `ImportarCsvResult` com erros por linha.
- `GET /api/pedidos/relatorio?inicio={date}&fim={date}` -> `RelatorioPedidoResponse` (balanço físico vs virtual; exclui CANCELADO)

`CadastroPedidoRequest`: `{ tipo: TipoPedido (obrigatório), cliente?: string, plataforma?: string, numeroExterno?: string, itens: [{ produtoId: number, quantidade: number>0 }] (não vazio) }` (sem campo numero: auto-numeração)
`PedidoResponse`: `{ id, numero, tipo, plataforma, numeroExterno, cliente, data, status: StatusPedido, modoBaixa: ModoBaixa, itens: [{ id, produtoId, produtoCodigo, quantidade }] }`
`RelatorioPedidoResponse`: `{ qtdFisico, totalUnidadesFisico, qtdVirtual, totalUnidadesVirtual, inicio, fim }`
`ImportarCsvResult`: `{ sucesso: boolean, pedidoId: number|null, numero: string|null, linhasProcessadas: number, erros: [{ linha: number, mensagem: string }] }`

## Expedições — `/api/expedicoes`
- `POST /api/expedicoes` body `CadastroExpedicaoRequest` -> 201 `ExpedicaoResponse` (cria PENDENTE)
- `GET /api/expedicoes` -> `ExpedicaoResponse[]`
- `GET /api/expedicoes/{id}` -> `ExpedicaoResponse`
- `POST /api/expedicoes/{id}/expedir` -> `ExpedicaoResponse` (baixa física se modo RESERVA; só marca enviado se BAIXA_DIRETA)
- `POST /api/expedicoes/{id}/cancelar` -> `ExpedicaoResponse` (reverte estoque conforme modo)

`CadastroExpedicaoRequest`: `{ pedidoId: number (obrigatório), transportadora?: string, observacao?: string }`
`ExpedicaoResponse`: `{ id, pedidoId, pedidoNumero, data, status: StatusExpedicao, transportadora, observacao }`

## Estratégias (painel) — `/api/estrategias/{area}`
`{area}` ∈ `estoque | pedido | recebimento | expedicao` (área desconhecida -> 404).
- `GET /api/estrategias/{area}` -> DTO da área
- `PUT /api/estrategias/{area}` body = DTO da área -> DTO atualizado

- ESTOQUE `EstrategiaEstoqueDto`: `{ estoqueMinimoPadrao: number>=0, alertaBaixoEstoqueAtivo: boolean }`
- PEDIDO `EstrategiaPedidoDto`: `{ modoBaixa: ModoBaixa, prefixoFisico: string, prefixoVirtual: string, numeroInicialFisico: number>0, numeroInicialVirtual: number>0, incremento: number>0, numeracaoAutomaticaAtiva: boolean }`
- RECEBIMENTO `EstrategiaRecebimentoDto`: `{ autoConfirmar: boolean }`
- EXPEDICAO `EstrategiaExpedicaoDto`: `{ observacoes: string }`

## Alertas — `/api/alertas`
- `GET /api/alertas` -> `AlertaResponse[]` (não lidos)
- `POST /api/alertas/{id}/marcar-lido` -> `AlertaResponse`
- `GET /api/alertas/produtos-baixo-estoque` -> `ProdutoBaixoEstoqueResponse[]`

`AlertaResponse`: `{ id, produtoId, produtoCodigo, produtoNome, saldoNoMomento, estoqueMinimo, dataHora (LocalDateTime), lido: boolean }`
`ProdutoBaixoEstoqueResponse`: `{ produtoId, codigo, nome, saldoFisico, saldoReservado, saldoDisponivel, estoqueMinimo }`
