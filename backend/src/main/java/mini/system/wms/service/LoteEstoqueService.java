package mini.system.wms.service;

import java.time.LocalDate;
import java.util.List;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import mini.system.wms.exception.BusinessException;
import mini.system.wms.exception.ConflictException;
import mini.system.wms.exception.EntityNotFoundException;
import mini.system.wms.repository.ProdutoRepository;
import mini.system.wms.util.HorarioOperacional;

@ApplicationScoped
public class LoteEstoqueService {
    public record Saldo(long saldoId, long produtoId, String sku, String produto, String lote, LocalDate validade,
            Long enderecoId, String endereco, int quantidade, int reservado, long loteId, boolean bloqueado) {}
    public record DestinoReserva(long loteId, long saldoId, String lote, String endereco, int quantidade) {}
    public record LoteExpedido(long saldoId, String lote, LocalDate validade, int devolvivel) {}

    public record Separacao(long saldoId, String lote, LocalDate validade, Long enderecoId, String endereco,
            int quantidade, int separadas, boolean bloqueado) {}
    public record Movimento(long id, long saldoId, String sku, String lote, String endereco,
            int quantidade, String tipo, Long documentoId, java.time.LocalDateTime ocorridoEm, String motivo) {}
    public record Mover(@NotNull Long saldoId, Long destinoId, @Positive int quantidade,
            @NotBlank @Size(max = 160) String motivo) {}
    public record Baixa(@NotNull Long saldoId, @Positive int quantidade, @NotBlank @Size(max = 160) String motivo) {}

    private static final String SALDOS = """
            select s.id, l.produto_id, p.codigo, p.nome, l.codigo, l.validade, s.endereco_id, e.codigo,
                s.quantidade, coalesce(r.quantidade, 0), l.id, l.bloqueado_em is not null
            from saldo_lote s join lote_estoque l on l.id = s.lote_id join produto p on p.id = l.produto_id
            left join endereco_estoque e on e.id = s.endereco_id
            left join lateral (select sum(quantidade) as quantidade from reserva_lote where saldo_id = s.id) r on true
            """;

    private final EntityManager em;
    private final ProdutoRepository produtos;
    private final EnderecamentoService enderecamento;

    public LoteEstoqueService(EntityManager em, ProdutoRepository produtos, EnderecamentoService enderecamento) {
        this.em = em;
        this.produtos = produtos;
        this.enderecamento = enderecamento;
    }

    public static String normalizar(String codigo) {
        return codigo == null || codigo.isBlank() ? null : codigo.strip();
    }

    public static void validarRastreio(boolean controla, String codigo, LocalDate validade) {
        if (controla && (normalizar(codigo) == null || validade == null)) {
            throw new BusinessException("Informe lote e validade para o produto controlado.");
        }
        if (!controla && (normalizar(codigo) != null || validade != null)) {
            throw new BusinessException("Ative o controle de lote no cadastro do produto antes de informar a validade.");
        }
    }

    @SuppressWarnings("unchecked")
    public List<Saldo> listar(Long produtoId, int pagina, boolean incluirZerados) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        var filtro = produtoId == null ? "" : " and l.produto_id = :produto ";
        var consulta = em.createNativeQuery(SALDOS + (incluirZerados ? " where true " : " where s.quantidade > 0 ") + filtro
                + " order by l.validade, l.id, s.id");
        if (produtoId != null) consulta.setParameter("produto", produtoId);
        List<Object[]> rows = consulta.setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return rows.stream().map(LoteEstoqueService::saldo).toList();
    }

    @SuppressWarnings("unchecked")
    public List<Movimento> historico(int pagina) {
        if (pagina < 0 || pagina > Integer.MAX_VALUE / 50) throw new BusinessException("Página inválida.");
        List<Object[]> rows = em.createNativeQuery("""
                select m.id,s.id,p.codigo,l.codigo,e.codigo,m.quantidade,m.tipo,m.documento_id,m.ocorrido_em,m.motivo
                from movimento_lote m join saldo_lote s on s.id = m.saldo_id join lote_estoque l on l.id = s.lote_id
                join produto p on p.id = l.produto_id left join endereco_estoque e on e.id = s.endereco_id order by m.id desc
                """).setFirstResult(pagina * 50).setMaxResults(50).getResultList();
        return rows.stream().map(r -> new Movimento(id(r[0]), id(r[1]), (String) r[2], (String) r[3],
                (String) r[4], qtd(r[5]), (String) r[6], opcional(r[7]), r[8] instanceof java.sql.Timestamp ts
                ? ts.toLocalDateTime() : (java.time.LocalDateTime) r[8], (String) r[9])).toList();
    }

    // Operações de estoque são serializadas pelo bloqueio do produto no livro-razão.
    public void receber(Long produto, String codigo, LocalDate validade, int quantidade, Long recebimento) {
        exigirValido(codigo, validade);
        receberEmPosicao(produto, codigo, validade, null, quantidade, "RECEBIMENTO", recebimento);
    }

    void receberEmPosicao(Long produto, String codigo, LocalDate validade, Long endereco, int quantidade,
            String tipo, Long documento) {
        var rows = em.createNativeQuery("""
                insert into lote_estoque (produto_id, codigo, validade) values (:produto,:codigo,:validade)
                on conflict (armazem_id, produto_id, codigo) do update set validade = lote_estoque.validade
                where lote_estoque.validade = excluded.validade returning id
                """).setParameter("produto", produto).setParameter("codigo", codigo)
                .setParameter("validade", validade).getResultList();
        if (rows.isEmpty()) throw new ConflictException("O lote " + codigo + " já tem outra validade cadastrada.");
        creditar(id(rows.getFirst()), produto, endereco, quantidade, tipo, documento, null);
    }

    public Saldo exigirSaldo(long produto, Long saldoId, boolean controla) {
        if (controla != (saldoId != null)) {
            throw new ConflictException(controla ? "Selecione o lote do produto." : "Este produto não controla lotes.");
        }
        if (saldoId == null) return null;
        return saldo(buscarSaldo(produto, saldoId));
    }

    public long revisao(long saldoId) {
        return id(em.createNativeQuery("select coalesce(max(id), 0) from movimento_lote where saldo_id = :saldo")
                .setParameter("saldo", saldoId).getSingleResult());
    }

    void alterarRastreado(long produto, long saldoId, int diferenca, String tipo, Long documento, String motivo,
            boolean exigirValidade, boolean reposicaoNaOrigem) {
        var row = buscarSaldo(produto, saldoId);
        if (exigirValidade) exigirValido((String) row[4], data(row[5]));
        if (diferenca < 0) {
            if (exigirValidade && (boolean) row[11]) throw loteBloqueado((String) row[4]);
            exigirLivre(row, -diferenca);
            retirar(row, -diferenca, tipo, documento, motivo);
        } else if (diferenca > 0) {
            creditar(id(row[10]), produto, reposicaoNaOrigem ? opcional(row[6]) : null,
                    diferenca, tipo, documento, motivo);
        }
    }

    private void creditar(long lote, long produto, Long endereco, int quantidade, String tipo, Long documento, String motivo) {
        long saldo = alterar(lote, endereco, quantidade);
        if (endereco != null) enderecamento.alterarSaldo(produto, endereco, quantidade);
        gravar(saldo, quantidade, tipo, documento, motivo);
    }

    private static void exigirValido(String codigo, LocalDate validade) {
        if (validade.isBefore(HorarioOperacional.hoje())) {
            throw new ConflictException("O lote " + codigo + " está vencido.");
        }
    }

    public Saldo consultarSaldo(long saldoId) {
        var row = (Object[]) em.createNativeQuery(SALDOS + " where s.id = :saldo")
                .setParameter("saldo", saldoId).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Saldo de lote não encontrado.");
        return saldo(row);
    }

    private Object[] buscarSaldo(long produto, long saldoId) {
        var row = (Object[]) em.createNativeQuery(SALDOS + " where s.id = :saldo and l.produto_id = :produto")
                .setParameter("saldo", saldoId).setParameter("produto", produto).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Saldo de lote não encontrado para este produto.");
        return row;
    }

    @SuppressWarnings("unchecked")
    public List<LoteExpedido> devolviveis(long pedido, long produto) {
        List<Object[]> rows = em.createNativeQuery("""
                with saidas as (
                    select m.saldo_id, m.quantidade from movimento_lote m
                    join expedicao e on e.id = m.documento_id
                    where e.pedido_id = :pedido and m.tipo in ('EXPEDICAO','ESTORNO_EXPEDICAO')
                    union all
                    select m.saldo_id, m.quantidade from movimento_lote m where m.documento_id = :pedido
                        and m.tipo in ('SAIDA_PEDIDO','ESTORNO_PEDIDO')
                ), expedidos as (
                    select s.lote_id, min(s.id) as saldo_id, -sum(saidas.quantidade) as quantidade
                    from saidas join saldo_lote s on s.id = saidas.saldo_id
                    join lote_estoque l on l.id = s.lote_id and l.produto_id = :produto
                    group by s.lote_id
                ), retornos as (
                    select s.lote_id, sum(r.quantidade) as quantidade from retorno_estoque r
                    join saldo_lote s on s.id = r.saldo_lote_id
                    where r.pedido_id = :pedido and r.produto_id = :produto group by s.lote_id
                )
                select e.saldo_id, l.codigo, l.validade, e.quantidade - coalesce(r.quantidade,0) as disponivel
                from expedidos e join lote_estoque l on l.id = e.lote_id
                left join retornos r on r.lote_id = e.lote_id
                where e.quantidade > coalesce(r.quantidade,0) order by l.validade,l.id
                """).setParameter("pedido", pedido).setParameter("produto", produto).getResultList();
        return rows.stream().map(r -> new LoteExpedido(id(r[0]), (String) r[1], data(r[2]), qtd(r[3]))).toList();
    }

    public void exigirDevolvivel(long pedido, long produto, long saldoId, int quantidade) {
        if (devolviveis(pedido, produto).stream().noneMatch(l -> l.saldoId() == saldoId && l.devolvivel() >= quantidade)) {
            throw new ConflictException("O lote selecionado não tem essa quantidade disponível para devolução neste pedido.");
        }
    }

    void reservar(Long pedido, Long produto, int quantidade) {
        distribuir(disponiveis(produto, null, true), quantidade, (r, n) -> reservarSaldo(pedido, id(r[0]), n),
                "Saldo disponível em lotes válidos insuficiente.");
    }

    int quantidadeReservada(long pedido, long lote) {
        return qtd(em.createNativeQuery("""
                select coalesce(sum(r.quantidade), 0) from reserva_lote r
                join saldo_lote s on s.id = r.saldo_id where r.pedido_id = :pedido and s.lote_id = :lote
                """).setParameter("pedido", pedido).setParameter("lote", lote).getSingleResult());
    }

    long quantidadeDisponivel(long produto) {
        return disponiveis(produto, null, true).stream().mapToLong(r -> (long) qtd(r[8]) - qtd(r[9])).sum();
    }

    List<DestinoReserva> realocar(long pedido, long produto, long lote, int quantidade) {
        var destinos = new java.util.ArrayList<DestinoReserva>();
        if (quantidade > 0) {
            distribuir(disponiveis(produto, null, true), quantidade, (r, n) -> {
                long saldo = id(r[0]);
                reservarSaldo(pedido, saldo, n);
                destinos.add(new DestinoReserva(id(r[10]), saldo, (String) r[4], (String) r[7], n));
            }, "Saldo livre em lotes válidos insuficiente para a realocação.");
        }
        em.createNativeQuery("""
                delete from reserva_lote where pedido_id = :pedido
                    and saldo_id in (select id from saldo_lote where lote_id = :lote)
                """).setParameter("pedido", pedido).setParameter("lote", lote).executeUpdate();
        return List.copyOf(destinos);
    }

    void baixarDireto(Long pedido, Long produto, int quantidade) {
        distribuir(disponiveis(produto, null, true), quantidade,
                (r, n) -> retirar(r, n, "SAIDA_PEDIDO", pedido, null), "Saldo disponível em lotes válidos insuficiente.");
    }

    void estornarRecebimento(Long produto, String codigo, int quantidade, Long recebimento) {
        distribuir(disponiveis(produto, codigo, false), quantidade,
                (r, n) -> retirar(r, n, "ESTORNO_RECEBIMENTO", recebimento, null),
                "O lote " + codigo + " não tem saldo livre suficiente para estornar a entrada.");
    }

    @SuppressWarnings("unchecked")
    private List<Object[]> disponiveis(Long produto, String codigo, boolean exigirValidade) {
        return em.createNativeQuery(SALDOS + """
                where l.produto_id = :produto and (cast(:codigo as varchar) is null or l.codigo = :codigo)
                    and (not :validar or (l.validade >= :hoje and l.bloqueado_em is null)) and s.quantidade > coalesce(r.quantidade, 0)
                order by l.validade, l.id, s.endereco_id nulls last, s.id
                """).setParameter("produto", produto).setParameter("codigo", codigo).setParameter("validar", exigirValidade)
                .setParameter("hoje", HorarioOperacional.hoje()).getResultList();
    }

    private void distribuir(List<Object[]> rows, int quantidade, java.util.function.ObjIntConsumer<Object[]> aplicar, String erro) {
        int restante = quantidade;
        for (var row : rows) {
            int usado = Math.min(restante, qtd(row[8]) - qtd(row[9]));
            aplicar.accept(row, usado);
            restante -= usado;
            if (restante == 0) return;
        }
        throw new ConflictException(erro);
    }

    private void reservarSaldo(Long pedido, long saldo, int quantidade) {
        em.createNativeQuery("""
                insert into reserva_lote (pedido_id, saldo_id, quantidade) values (:pedido,:saldo,:quantidade)
                on conflict (armazem_id,pedido_id,saldo_id) do update set quantidade = reserva_lote.quantidade + excluded.quantidade
                """).setParameter("pedido", pedido).setParameter("saldo", saldo).setParameter("quantidade", quantidade).executeUpdate();
    }

    public void exigirPedidoSemBloqueio(Long pedido) {
        var reserva = (Object[]) em.createNativeQuery("""
                select l.codigo, l.bloqueado_em is not null from reserva_lote r
                join saldo_lote s on s.id = r.saldo_id join lote_estoque l on l.id = s.lote_id
                where r.pedido_id = :pedido and (l.bloqueado_em is not null or l.validade < :hoje)
                order by l.id limit 1
                """).setParameter("pedido", pedido).setParameter("hoje", HorarioOperacional.hoje()).getSingleResultOrNull();
        if (reserva != null) {
            if ((boolean) reserva[1]) throw loteBloqueado((String) reserva[0]);
            throw new ConflictException("O lote " + reserva[0] + " está vencido. Consulte a rastreabilidade do lote.");
        }
        exigirSaidaSemBloqueio(pedido, "SAIDA_PEDIDO", "ESTORNO_PEDIDO");
    }

    public void exigirExpedicaoSemBloqueio(Long expedicao) {
        exigirSaidaSemBloqueio(expedicao, "EXPEDICAO", "ESTORNO_EXPEDICAO");
    }

    private void exigirSaidaSemBloqueio(Long documento, String saida, String estorno) {
        var codigo = em.createNativeQuery("""
                select l.codigo from movimento_lote m join saldo_lote s on s.id = m.saldo_id
                join lote_estoque l on l.id = s.lote_id
                where m.documento_id = :id and m.tipo in (:saida,:estorno) and l.bloqueado_em is not null
                group by l.id having sum(m.quantidade) < 0 limit 1
                """).setParameter("id", documento).setParameter("saida", saida).setParameter("estorno", estorno)
                .getSingleResultOrNull();
        if (codigo != null) throw loteBloqueado((String) codigo);
    }

    private static ConflictException loteBloqueado(String codigo) {
        return new ConflictException("O lote " + codigo + " está bloqueado. Consulte a rastreabilidade do lote.");
    }

    public void liberar(Long pedido) {
        em.createNativeQuery("delete from reserva_lote where pedido_id = :pedido").setParameter("pedido", pedido).executeUpdate();
    }

    public void preservarLeituras(Long pedido) {
        em.createNativeQuery("""
                delete from reserva_lote r where r.pedido_id = :pedido and not exists (
                    select 1 from leitura_saida l where l.pedido_id = r.pedido_id and l.saldo_lote_id = r.saldo_id
                        and l.etapa = 'SEPARACAO')
                """).setParameter("pedido", pedido).executeUpdate();
        em.createNativeQuery("""
                update reserva_lote r set quantidade = (
                    select sum(l.quantidade) from leitura_saida l where l.pedido_id = r.pedido_id
                        and l.saldo_lote_id = r.saldo_id and l.etapa = 'SEPARACAO')
                where r.pedido_id = :pedido
                """).setParameter("pedido", pedido).executeUpdate();
    }

    @SuppressWarnings("unchecked")
    public List<Separacao> separar(Long pedido, Long produto) {
        List<Object[]> rows = em.createNativeQuery("""
                select s.id,l.codigo,l.validade,s.endereco_id,e.codigo,r.quantidade,coalesce(sum(ls.quantidade),0),l.bloqueado_em is not null
                from reserva_lote r join saldo_lote s on s.id = r.saldo_id join lote_estoque l on l.id = s.lote_id
                left join endereco_estoque e on e.id = s.endereco_id
                left join leitura_saida ls on ls.saldo_lote_id = s.id and ls.pedido_id = r.pedido_id and ls.etapa = 'SEPARACAO'
                where r.pedido_id = :pedido and l.produto_id = :produto
                group by s.id,l.codigo,l.validade,e.codigo,r.quantidade,l.bloqueado_em order by l.validade,s.id
                """).setParameter("pedido", pedido).setParameter("produto", produto).getResultList();
        return rows.stream().map(r -> new Separacao(id(r[0]), (String) r[1], data(r[2]), opcional(r[3]),
                (String) r[4], qtd(r[5]), qtd(r[6]), (boolean) r[7])).toList();
    }

    public void validarSeparacao(Long pedido, Long produto, Long saldo, Long endereco, int quantidade) {
        produtos.findById(produto, LockModeType.PESSIMISTIC_WRITE);
        var reservado = separar(pedido, produto).stream()
                .filter(r -> saldo != null && r.saldoId() == saldo).findFirst().orElse(null);
        if (reservado != null && reservado.bloqueado()) throw loteBloqueado(reservado.lote());
        if (reservado == null || !java.util.Objects.equals(reservado.enderecoId(), endereco)
                || reservado.validade().isBefore(HorarioOperacional.hoje())
                || reservado.quantidade() - reservado.separadas() < quantidade) {
            throw new ConflictException("Selecione um lote válido com a quantidade reservada para esta retirada.");
        }
    }

    @SuppressWarnings("unchecked")
    public void expedir(Long pedido, Long expedicao, Long produto, int quantidade) {
        List<Object[]> rows = em.createNativeQuery(SALDOS + """
                join reserva_lote pr on pr.saldo_id = s.id
                where pr.pedido_id = :pedido and l.produto_id = :produto order by l.validade,s.id
                """).setParameter("pedido", pedido).setParameter("produto", produto).getResultList();
        var sugestoes = separar(pedido, produto);
        sugestoes.stream().filter(Separacao::bloqueado).findFirst()
                .ifPresent(s -> { throw loteBloqueado(s.lote()); });
        if (sugestoes.stream().mapToLong(Separacao::quantidade).sum() != quantidade
                || sugestoes.stream().anyMatch(s -> s.validade().isBefore(HorarioOperacional.hoje()))) {
            throw new ConflictException("A reserva contém lote vencido ou incompleto. Resolva a separação antes de expedir.");
        }
        var quantidades = sugestoes.stream().collect(java.util.stream.Collectors.toMap(Separacao::saldoId, Separacao::quantidade));
        for (var row : rows) {
            long saldo = id(row[0]);
            em.createNativeQuery("delete from reserva_lote where pedido_id = :pedido and saldo_id = :saldo")
                    .setParameter("pedido", pedido).setParameter("saldo", saldo).executeUpdate();
            retirar(row, quantidades.get(saldo), "EXPEDICAO", expedicao, null);
        }
    }

    @SuppressWarnings("unchecked")
    void restaurar(Long documento, Long produto, int quantidade, Long pedido, String saida, String estorno) {
        List<Object[]> rows = em.createNativeQuery("""
                select s.id,s.lote_id,s.endereco_id,-sum(m.quantidade) as pendente
                from movimento_lote m join saldo_lote s on s.id = m.saldo_id join lote_estoque l on l.id = s.lote_id
                where m.documento_id = :documento and l.produto_id = :produto and m.tipo in (:saida,:estorno)
                group by s.id having sum(m.quantidade) < 0 order by s.id desc
                """).setParameter("documento", documento).setParameter("produto", produto)
                .setParameter("saida", saida).setParameter("estorno", estorno).getResultList();
        int restante = quantidade;
        for (var row : rows) {
            int devolver = Math.min(restante, qtd(row[3]));
            Long endereco = opcional(row[2]);
            long saldo = alterar(id(row[1]), endereco, devolver);
            if (endereco != null) enderecamento.alterarSaldo(produto, endereco, devolver);
            gravar(saldo, devolver, estorno, documento, null);
            if (pedido != null) reservarSaldo(pedido, saldo, devolver);
            restante -= devolver;
            if (restante == 0) return;
        }
        throw new ConflictException("A movimentação original não tem saldo rastreável por lote para o estorno.");
    }

    public void mover(Mover request) {
        var row = bloquearSaldo(request.saldoId());
        Long origem = opcional(row[6]);
        if (java.util.Objects.equals(origem, request.destinoId())) throw new BusinessException("Escolha um endereço diferente.");
        if (request.destinoId() != null) enderecamento.saldoNoEndereco(id(row[1]), request.destinoId());
        exigirLivre(row, request.quantidade());
        retirar(row, request.quantidade(), "TRANSFERENCIA_POSICAO", null, request.motivo());
        long destino = alterar(id(row[10]), request.destinoId(), request.quantidade());
        if (request.destinoId() != null) enderecamento.alterarSaldo(id(row[1]), request.destinoId(), request.quantidade());
        gravar(destino, request.quantidade(), "TRANSFERENCIA_POSICAO", null, request.motivo());
    }

    long saldoSemEndereco(long produto, String lote) {
        var saldo = em.createNativeQuery("""
                select s.id from saldo_lote s join lote_estoque l on l.id = s.lote_id
                where l.produto_id = :produto and l.codigo = :lote and s.endereco_id is null
                """).setParameter("produto", produto).setParameter("lote", lote).getSingleResultOrNull();
        if (saldo == null) throw new ConflictException("O lote não tem saldo em Sem endereço.");
        return id(saldo);
    }

    List<Saldo> saldosValidosEnderecados(long produto) {
        return em.unwrap(org.hibernate.Session.class).createNativeQuery(SALDOS + """
                where l.produto_id = :produto and s.endereco_id is not null and s.quantidade > coalesce(r.quantidade,0)
                    and l.bloqueado_em is null and l.validade >= :hoje
                order by l.validade,e.codigo,s.id
                """, Object[].class).setParameter("produto", produto).setParameter("hoje", HorarioOperacional.hoje())
                .getResultList().stream().map(LoteEstoqueService::saldo).toList();
    }

    public long baixar(Baixa request) {
        var row = bloquearSaldo(request.saldoId());
        exigirLivre(row, request.quantidade());
        retirar(row, request.quantidade(), "BAIXA", null, request.motivo());
        return id(row[1]);
    }

    private Object[] bloquearSaldo(Long saldo) {
        var row = (Object[]) em.createNativeQuery(SALDOS + " where s.id = :saldo").setParameter("saldo", saldo).getSingleResultOrNull();
        if (row == null) throw new EntityNotFoundException("Saldo de lote não encontrado.");
        produtos.findById(id(row[1]), LockModeType.PESSIMISTIC_WRITE);
        return (Object[]) em.createNativeQuery(SALDOS + " where s.id = :saldo").setParameter("saldo", saldo).getSingleResult();
    }

    private void exigirLivre(Object[] row, int quantidade) {
        if (qtd(row[8]) - qtd(row[9]) < quantidade) throw new ConflictException("Quantidade superior ao saldo livre do lote.");
    }

    private void retirar(Object[] row, int quantidade, String tipo, Long documento, String motivo) {
        Long endereco = opcional(row[6]);
        long saldo = alterar(id(row[10]), endereco, -quantidade);
        if (endereco != null) enderecamento.alterarSaldo(id(row[1]), endereco, -quantidade);
        gravar(saldo, -quantidade, tipo, documento, motivo);
    }

    private long alterar(long lote, Long endereco, int quantidade) {
        if (quantidade < 0) {
            return id(em.createNativeQuery("""
                    update saldo_lote set quantidade = quantidade + :quantidade
                    where lote_id = :lote and endereco_id is not distinct from cast(:endereco as bigint)
                    returning id
                    """).setParameter("quantidade", quantidade).setParameter("lote", lote)
                    .setParameter("endereco", endereco).getSingleResult());
        }
        return id(em.createNativeQuery("""
                insert into saldo_lote (lote_id,endereco_id,quantidade) values (:lote,cast(:endereco as bigint),:quantidade)
                on conflict (armazem_id,lote_id,endereco_id) do update set quantidade = saldo_lote.quantidade + excluded.quantidade
                returning id
                """).setParameter("lote", lote).setParameter("endereco", endereco).setParameter("quantidade", quantidade).getSingleResult());
    }

    private void gravar(long saldo, int quantidade, String tipo, Long documento, String motivo) {
        em.createNativeQuery("""
                insert into movimento_lote (saldo_id,quantidade,tipo,documento_id,ocorrido_em,motivo)
                values (:saldo,:quantidade,:tipo,cast(:documento as bigint),:agora,cast(:motivo as varchar))
                """).setParameter("saldo", saldo).setParameter("quantidade", quantidade).setParameter("tipo", tipo)
                .setParameter("documento", documento).setParameter("agora", HorarioOperacional.agora())
                .setParameter("motivo", motivo).executeUpdate();
    }

    private static Saldo saldo(Object[] r) {
        return new Saldo(id(r[0]),id(r[1]),(String) r[2],(String) r[3],(String) r[4],data(r[5]),opcional(r[6]),
                (String) r[7],qtd(r[8]),qtd(r[9]),id(r[10]),(boolean) r[11]);
    }

    public static LocalDate data(Object valor) {
        if (valor == null) return null; return valor instanceof java.sql.Date d ? d.toLocalDate() : (LocalDate) valor; }
    private static Long opcional(Object valor) { return valor == null ? null : id(valor); }
    private static long id(Object valor) { return ((Number) valor).longValue(); }
    private static int qtd(Object valor) { return ((Number) valor).intValue(); }
}
